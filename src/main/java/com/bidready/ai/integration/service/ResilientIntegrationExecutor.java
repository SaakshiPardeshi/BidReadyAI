package com.bidready.ai.integration.service;

import com.bidready.ai.common.VerificationLabel;
import com.bidready.ai.integration.domain.IntegrationConfig;
import com.bidready.ai.integration.domain.IntegrationMode;
import com.bidready.ai.integration.spi.ExternalVerificationAdapter;
import com.bidready.ai.integration.spi.ExternalVerificationAdapter.AdapterVerificationRequest;
import com.bidready.ai.integration.spi.ExternalVerificationAdapter.AdapterVerificationResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

import java.net.InetAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

/**
 * Resilience wrapper applying mode checks, sliding-window rate limits, per-attempt timeouts,
 * bounded retries, SSRF-guarded outbound HTTP verification when LIVE_CONFIGURED,
 * and honest unavailability degradation (never fabricating live results).
 */
@Component
public class ResilientIntegrationExecutor {

    private final Map<String, Deque<Instant>> rateWindows = new ConcurrentHashMap<>();
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    public ResilientIntegrationExecutor() {
        this.objectMapper = JsonMapper.builder().build();
    }

    @Autowired
    public ResilientIntegrationExecutor(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper != null ? objectMapper : JsonMapper.builder().build();
    }

    public ExecutionOutcome execute(
            ExternalVerificationAdapter adapter,
            IntegrationConfig config,
            AdapterVerificationRequest request) {
        String code = config.getProviderCode();
        if (config.getMode() == IntegrationMode.DISABLED) {
            return new ExecutionOutcome(VerificationLabel.NOT_INTEGRATED, false, 0,
                    "Connector " + code + " is DISABLED in registry.", Map.of(), 0L, 1, "Connector disabled");
        }
        if (config.getMode() == IntegrationMode.LIVE_CONFIGURED) {
            if (config.getEndpointUrl() == null || config.getEndpointUrl().isBlank()) {
                return new ExecutionOutcome(VerificationLabel.UNAVAILABLE, false, 503,
                        "Connector " + code + " is set to LIVE_CONFIGURED without an authorized endpoint URL.",
                        Map.of(), 0L, 1, "Missing endpoint URL");
            }
        }
        if (!allowRate(code, Math.max(config.getRateLimitRpm(), 1))) {
            return new ExecutionOutcome(VerificationLabel.UNAVAILABLE, false, 429,
                    "Rate limit (" + config.getRateLimitRpm() + " RPM) exceeded for " + code + ".",
                    Map.of(), 0L, 1, "Rate limit exceeded");
        }

        if (config.getMode() == IntegrationMode.LIVE_CONFIGURED) {
            return executeLiveHttp(config, request);
        }

        if (adapter == null) {
            return new ExecutionOutcome(VerificationLabel.NOT_INTEGRATED, false, 501,
                    "No Java adapter registered for provider " + code + ".", Map.of(), 0L, 1, "Adapter missing");
        }

        long startNs = System.nanoTime();
        int maxAttempts = 1 + Math.max(0, config.getMaxRetries());
        int timeoutMs = Math.max(10, config.getTimeoutMs());
        String lastError = null;
        int lastStatus = 503;

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                AdapterVerificationResponse resp = CompletableFuture
                        .supplyAsync(() -> adapter.verify(request))
                        .get(timeoutMs, TimeUnit.MILLISECONDS);
                long latencyMs = (System.nanoTime() - startNs) / 1_000_000L;
                return new ExecutionOutcome(
                        resp.verificationLabel(),
                        resp.verified(),
                        resp.httpStatus(),
                        resp.summary(),
                        resp.details(),
                        latencyMs,
                        attempt,
                        resp.verified() ? null : resp.summary()
                );
            } catch (TimeoutException tex) {
                lastStatus = 504;
                lastError = "Timeout after " + timeoutMs + "ms (attempt " + attempt + "/" + maxAttempts + ")";
            } catch (InterruptedException iex) {
                Thread.currentThread().interrupt();
                lastStatus = 503;
                lastError = "Interrupted during upstream call";
                break;
            } catch (ExecutionException eex) {
                Throwable cause = eex.getCause() != null ? eex.getCause() : eex;
                lastStatus = 503;
                lastError = cause.getMessage();
            }
        }

        long latencyMs = (System.nanoTime() - startNs) / 1_000_000L;
        return new ExecutionOutcome(
                VerificationLabel.UNAVAILABLE,
                false,
                lastStatus,
                "External verification unavailable for " + code + " after " + maxAttempts + " attempt(s): " + lastError,
                Map.of("attempts", maxAttempts, "timeoutMs", timeoutMs),
                latencyMs,
                maxAttempts,
                lastError
        );
    }

    private ExecutionOutcome executeLiveHttp(IntegrationConfig config, AdapterVerificationRequest request) {
        String code = config.getProviderCode();
        URI targetUri;
        try {
            targetUri = URI.create(config.getEndpointUrl().trim());
            validateExternalHttpsUri(targetUri);
        } catch (Exception ex) {
            return new ExecutionOutcome(VerificationLabel.UNAVAILABLE, false, 400,
                    "Rejected unsafe or invalid LIVE_CONFIGURED endpoint URL for " + code + ": " + ex.getMessage(),
                    Map.of("endpointUrl", config.getEndpointUrl()), 0L, 1, ex.getMessage());
        }

        long startNs = System.nanoTime();
        int maxAttempts = 1 + Math.max(0, config.getMaxRetries());
        int timeoutMs = Math.max(100, config.getTimeoutMs());
        String lastError = null;
        int lastStatus = 503;

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("providerCode", code);
        payload.put("identifier", request.identifier());
        payload.put("legalName", request.legalName());
        payload.put("parameters", request.parameters() != null ? request.parameters() : Map.of());
        String payloadJson = objectMapper.writeValueAsString(payload);

        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                HttpRequest.Builder reqBuilder = HttpRequest.newBuilder(targetUri)
                        .timeout(Duration.ofMillis(timeoutMs))
                        .header("Content-Type", "application/json")
                        .header("Accept", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(payloadJson));

                HttpResponse<String> response = httpClient.send(reqBuilder.build(), HttpResponse.BodyHandlers.ofString());
                lastStatus = response.statusCode();
                if (lastStatus >= 200 && lastStatus < 300) {
                    long latencyMs = (System.nanoTime() - startNs) / 1_000_000L;
                    JsonNode root = response.body() != null && !response.body().isBlank()
                            ? objectMapper.readTree(response.body()) : null;
                    boolean verified = root == null || !root.has("verified") || root.path("verified").asBoolean(false);
                    String summary = (root != null && root.hasNonNull("summary"))
                            ? root.path("summary").asText()
                            : "[LIVE_VERIFIED] Upstream " + code + " responded HTTP " + lastStatus;
                    Map<String, Object> details = new LinkedHashMap<>();
                    details.put("endpointHost", targetUri.getHost());
                    details.put("httpStatus", lastStatus);
                    if (root != null) {
                        details.put("upstreamResponse", root.toString());
                    }
                    return new ExecutionOutcome(VerificationLabel.LIVE_VERIFIED, verified, lastStatus,
                            summary, details, latencyMs, attempt, verified ? null : summary);
                }
                lastError = "Upstream HTTP " + lastStatus;
            } catch (InterruptedException iex) {
                Thread.currentThread().interrupt();
                lastError = "Interrupted during live HTTP call";
                break;
            } catch (Exception ex) {
                lastError = ex.getMessage();
            }
        }

        long latencyMs = (System.nanoTime() - startNs) / 1_000_000L;
        return new ExecutionOutcome(
                VerificationLabel.UNAVAILABLE,
                false,
                lastStatus,
                "Live HTTP verification failed for " + code + " (" + targetUri.getHost() + ") after "
                        + maxAttempts + " attempt(s): " + lastError,
                Map.of("endpointHost", targetUri.getHost(), "attempts", maxAttempts),
                latencyMs,
                maxAttempts,
                lastError
        );
    }

    private void validateExternalHttpsUri(URI uri) throws Exception {
        String scheme = uri.getScheme() != null ? uri.getScheme().toLowerCase(Locale.ROOT) : "";
        if (!"https".equals(scheme)) {
            throw new IllegalArgumentException("Live integration endpoints must use HTTPS.");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("Endpoint host is missing.");
        }
        for (InetAddress addr : InetAddress.getAllByName(host)) {
            if (addr.isAnyLocalAddress() || addr.isLoopbackAddress() || addr.isLinkLocalAddress()
                    || addr.isSiteLocalAddress() || addr.isMulticastAddress()) {
                throw new IllegalArgumentException("Loopback or private network endpoints are blocked.");
            }
        }
    }

    private boolean allowRate(String providerCode, int limitRpm) {
        Deque<Instant> q = rateWindows.computeIfAbsent(providerCode, k -> new ArrayDeque<>());
        Instant cutoff = Instant.now().minusSeconds(60);
        synchronized (q) {
            while (!q.isEmpty() && q.peekFirst().isBefore(cutoff)) {
                q.pollFirst();
            }
            if (q.size() >= limitRpm) {
                return false;
            }
            q.addLast(Instant.now());
            return true;
        }
    }

    public record ExecutionOutcome(
            VerificationLabel verificationLabel,
            boolean verified,
            int httpStatus,
            String summary,
            Map<String, Object> details,
            long latencyMs,
            int attemptsUsed,
            String errorMessage
    ) {
    }
}
