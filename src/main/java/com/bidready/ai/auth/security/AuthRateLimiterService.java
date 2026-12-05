package com.bidready.ai.auth.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sliding-window per-IP and per-account rate limiter for authentication & registration endpoints.
 */
@Service
public class AuthRateLimiterService {

    private static final int MAX_TRACKED_KEYS = 10_000;

    private final int maxRequestsPerMinute;
    private final Map<String, Deque<Instant>> windows = new ConcurrentHashMap<>();

    public AuthRateLimiterService(
            @Value("${bidready.security.auth-rate-limit-per-minute:30}") int maxRequestsPerMinute) {
        this.maxRequestsPerMinute = Math.max(1, maxRequestsPerMinute);
    }

    public boolean tryAcquire(String key) {
        if (key == null || key.isBlank()) {
            return true;
        }
        if (windows.size() > MAX_TRACKED_KEYS) {
            pruneExpired();
        }
        Deque<Instant> q = windows.computeIfAbsent(key, k -> new ArrayDeque<>());
        Instant now = Instant.now();
        Instant cutoff = now.minusSeconds(60);
        synchronized (q) {
            while (!q.isEmpty() && q.peekFirst().isBefore(cutoff)) {
                q.pollFirst();
            }
            if (q.size() >= maxRequestsPerMinute) {
                return false;
            }
            q.addLast(now);
            return true;
        }
    }

    public void resetForKey(String key) {
        if (key != null) {
            windows.remove(key);
        }
    }

    private void pruneExpired() {
        Instant cutoff = Instant.now().minusSeconds(60);
        windows.entrySet().removeIf(entry -> {
            Deque<Instant> q = entry.getValue();
            synchronized (q) {
                while (!q.isEmpty() && q.peekFirst().isBefore(cutoff)) {
                    q.pollFirst();
                }
                return q.isEmpty();
            }
        });
    }
}
