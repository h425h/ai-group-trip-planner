package com.example.demo.service;

import com.example.demo.model.User;
import com.example.demo.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/** One-use, purpose-specific reset codes. Unlike sign-in codes, these never create a login session. */
@Service
@RequiredArgsConstructor
public class PasswordResetService {
    private final UserRepository users;
    private final BCryptPasswordEncoder passwords;
    private final EmailService email;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, Challenge> challenges = new HashMap<>();
    private final Map<String, Deque<Instant>> requestsByEmail = new HashMap<>();
    private final Map<String, Deque<Instant>> requestsByClient = new HashMap<>();

    public synchronized void requestReset(String address, String clientAddress) {
        String normalized = LoginCodeService.normalize(address);
        Instant now = Instant.now();
        prune(requestsByEmail, now);
        prune(requestsByClient, now);
        challenges.entrySet().removeIf(entry -> !entry.getValue().expires.isAfter(now));
        Deque<Instant> emailHistory = requestsByEmail.computeIfAbsent(normalized, key -> new ArrayDeque<>());
        Deque<Instant> clientHistory = requestsByClient.computeIfAbsent(
                clientAddress == null ? "unknown" : clientAddress, key -> new ArrayDeque<>());
        if (!emailHistory.isEmpty() && emailHistory.getLast().plusSeconds(60).isAfter(now)) {
            throw new LoginCodeService.RateLimitException("Please wait 60 seconds before requesting another code.");
        }
        if (emailHistory.size() >= 6 || clientHistory.size() >= 20 || challenges.size() >= 10000) {
            throw new LoginCodeService.RateLimitException("Too many requests. Please try again later.");
        }
        emailHistory.add(now);
        clientHistory.add(now);

        // Same public response whether this address has an account or not.
        if (users.findByEmailIgnoreCase(normalized).isEmpty()) return;
        String code = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
        String salt = UUID.randomUUID().toString();
        email.sendPasswordResetEmail(normalized, code);
        challenges.put(normalized, new Challenge(salt, digest(salt + code), now.plusSeconds(600)));
    }

    @Transactional
    public synchronized void resetPassword(String address, String code, String newPassword) {
        String normalized = LoginCodeService.normalize(address);
        AuthService.validatePassword(newPassword);
        Instant now = Instant.now();
        Challenge challenge = challenges.get(normalized);
        if (challenge == null || !challenge.expires.isAfter(now)) {
            challenges.remove(normalized);
            throw new IllegalArgumentException("Invalid or expired code. Request a new one.");
        }
        challenge.attempts++;
        boolean valid = code != null && code.matches("[0-9]{6}")
                && MessageDigest.isEqual(challenge.hash, digest(challenge.salt + code));
        if (!valid) {
            if (challenge.attempts >= 5) challenges.remove(normalized);
            throw new IllegalArgumentException("Invalid or expired code. Request a new one.");
        }
        User user = users.findByEmailIgnoreCase(normalized)
                .orElseThrow(() -> new IllegalArgumentException("Invalid or expired code. Request a new one."));
        user.setPassword(passwords.encode(newPassword));
        user.setSessionVersion((user.getSessionVersion() == null ? 0L : user.getSessionVersion()) + 1);
        user.setEmailVerified(true); // The code proves ownership of this address.
        users.save(user);
        challenges.remove(normalized); // Single-use.
    }

    private static byte[] digest(String input) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(input.getBytes(StandardCharsets.UTF_8));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void prune(Map<String, Deque<Instant>> histories, Instant now) {
        histories.values().forEach(history -> {
            while (!history.isEmpty() && !history.getFirst().plusSeconds(3600).isAfter(now)) history.removeFirst();
        });
        histories.entrySet().removeIf(entry -> entry.getValue().isEmpty());
    }

    private static class Challenge {
        final String salt;
        final byte[] hash;
        final Instant expires;
        int attempts;

        Challenge(String salt, byte[] hash, Instant expires) {
            this.salt = salt;
            this.hash = hash;
            this.expires = expires;
        }
    }
}
