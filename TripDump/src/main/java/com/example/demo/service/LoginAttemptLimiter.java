package com.example.demo.service;

import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

/** In-memory limit on unsuccessful password logins; suitable for the single-server deployment. */
@Service
public class LoginAttemptLimiter {
    private static final int MAX_ACCOUNT_ATTEMPTS = 8;
    private static final int MAX_CLIENT_ATTEMPTS = 30;
    private static final long WINDOW_SECONDS = 15 * 60;
    private final Map<String, Deque<Instant>> byEmail = new HashMap<>();
    private final Map<String, Deque<Instant>> byClient = new HashMap<>();

    private static String emailKey(String email) {
        return email == null ? "" : email.trim().toLowerCase(java.util.Locale.ROOT);
    }
    private static String clientKey(String client) {
        return client == null ? "unknown" : client;
    }
    private static void prune(Map<String, Deque<Instant>> entries, Instant now) {
        entries.values().forEach(attempts -> {
            while (!attempts.isEmpty() && !attempts.getFirst().plusSeconds(WINDOW_SECONDS).isAfter(now)) attempts.removeFirst();
        });
        entries.entrySet().removeIf(entry -> entry.getValue().isEmpty());
    }

    public synchronized void check(String email, String client) {
        Instant now = Instant.now();
        prune(byEmail, now);
        prune(byClient, now);
        if (byEmail.getOrDefault(emailKey(email), new ArrayDeque<>()).size() >= MAX_ACCOUNT_ATTEMPTS
                || byClient.getOrDefault(clientKey(client), new ArrayDeque<>()).size() >= MAX_CLIENT_ATTEMPTS) {
            throw new LoginCodeService.RateLimitException("Too many sign-in attempts. Try again later.");
        }
    }

    public synchronized void failed(String email, String client) {
        Instant now = Instant.now();
        prune(byEmail, now);
        prune(byClient, now);
        byEmail.computeIfAbsent(emailKey(email), key -> new ArrayDeque<>()).add(now);
        byClient.computeIfAbsent(clientKey(client), key -> new ArrayDeque<>()).add(now);
    }

    public synchronized void succeeded(String email) {
        byEmail.remove(emailKey(email));
    }
}
