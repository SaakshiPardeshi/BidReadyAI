package com.bidready.ai.config;

import okhttp3.MediaType;
import okhttp3.Response;
import okhttp3.ResponseBody;
import org.springframework.ai.openai.http.okhttp.OpenAiHttpClientBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

/**
 * Normalizes OpenAI-compatible provider responses (such as Google Gemini /embeddings)
 * that omit the optional-in-practice {@code usage} object required by openai-java's strict parser.
 */
@Configuration
public class OpenAiCompatibilityConfig {

    @Bean
    public OpenAiHttpClientBuilderCustomizer embeddingUsageNormalizationCustomizer(ObjectMapper objectMapper) {
        return builder -> builder.interceptor(chain -> {
            Response response = chain.proceed(chain.request());
            String path = chain.request().url().encodedPath();
            if (!response.isSuccessful() || !path.endsWith("/embeddings")) {
                return response;
            }
            ResponseBody body = response.body();
            if (body == null) {
                return response;
            }
            MediaType contentType = body.contentType();
            String raw = body.string();
            try {
                JsonNode root = objectMapper.readTree(raw);
                if (root instanceof ObjectNode obj && obj.has("data") && !obj.has("usage")) {
                    ObjectNode usage = obj.putObject("usage");
                    usage.put("prompt_tokens", 0);
                    usage.put("total_tokens", 0);
                    String patched = objectMapper.writeValueAsString(obj);
                    return response.newBuilder()
                            .body(ResponseBody.create(patched, contentType))
                            .build();
                }
            } catch (Exception ignored) {
                // Fall back to original payload if not valid JSON
            }
            return response.newBuilder()
                    .body(ResponseBody.create(raw, contentType))
                    .build();
        });
    }
}
