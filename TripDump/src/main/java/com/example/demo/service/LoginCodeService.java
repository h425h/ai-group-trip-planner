package com.example.demo.service;

import com.example.demo.model.User;
import com.example.demo.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.time.*;
import java.util.*;

/** Short-lived, email-bound challenges. Codes never appear in logs or API responses. */
@Service
@RequiredArgsConstructor
public class LoginCodeService {
    private final UserRepository users;
    private final BCryptPasswordEncoder passwords;
    private final EmailService email;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, Challenge> challenges = new HashMap<>();
    private final Map<String, Deque<Instant>> sends = new HashMap<>();
    private final Map<String, Deque<Instant>> clientSends = new HashMap<>();
    private final Clock clock = Clock.systemUTC();

    public void requestCode(String address, String clientId) {
        String normalized = normalize(address);
        Instant now = clock.instant();
        synchronized (this) {
        prune(sends, now); prune(clientSends, now);
        challenges.entrySet().removeIf(e -> !e.getValue().expires.isAfter(now));
        var history = sends.computeIfAbsent(normalized, ignored -> new ArrayDeque<>());
        var clientHistory = clientSends.computeIfAbsent(clientId, ignored -> new ArrayDeque<>());
        if (!history.isEmpty() && history.getLast().plusSeconds(60).isAfter(now))
            throw new RateLimitException("Please wait 60 seconds before requesting another code.");
        if (history.size() >= 6 || clientHistory.size() >= 20 || challenges.size() >= 10000)
            throw new RateLimitException("Too many requests. Please try again later.");
        history.add(now); clientHistory.add(now);
        }
        String code = String.format(Locale.ROOT, "%06d", random.nextInt(1_000_000));
        String salt = UUID.randomUUID().toString();
        email.sendVerificationEmail(normalized, code);
        synchronized (this) {
            challenges.put(normalized, new Challenge(salt, digest(salt + code), now.plusSeconds(600)));
        }
    }

    public User verifyCode(String address, String code) {
        return verifyCode(address, code, false);
    }

    public User verifyCode(String address, String code, boolean verifiedSignupSession) {
        return verifyCode(address, code, verifiedSignupSession, null);
    }

    public synchronized User verifyCode(String address, String code, boolean verifiedSignupSession, String displayName) {
        String normalized = normalize(address);
        Challenge challenge = challenges.get(normalized);
        if (challenge == null || !challenge.expires.isAfter(clock.instant())) {
            challenges.remove(normalized);
            throw new IllegalArgumentException("This code is invalid or expired. Request a new code.");
        }
        challenge.attempts++;
        boolean matches = code != null && code.matches("[0-9]{6}")
                && MessageDigest.isEqual(challenge.hash, digest(challenge.salt + code));
        if (!matches) {
            if (challenge.attempts >= 5) challenges.remove(normalized);
            throw new IllegalArgumentException(challenge.attempts >= 5
                    ? "Too many incorrect attempts. Request a new code." : "Incorrect code. Please try again.");
        }
        User user = users.findByEmailIgnoreCase(normalized).orElseGet(() -> User.builder()
                .email(normalized).name(newAccountName(displayName, normalized))
                .password(passwords.encode(UUID.randomUUID().toString())).build());
        // An unverified password may have been chosen by someone who does not own this email.
        if (!user.isEmailVerified() && !verifiedSignupSession)
            user.setPassword(passwords.encode(UUID.randomUUID().toString()));
        user.setEmailVerified(true);
        user.setVerificationToken(null);
        user = users.save(user);
        challenges.remove(normalized);
        return user;
    }

    private static String newAccountName(String proposed, String email) {
        if (proposed == null || proposed.isBlank()) return email.substring(0, email.indexOf('@'));
        String name = proposed.trim();
        if (name.length() > 80 || name.length() < 2 || name.chars().anyMatch(Character::isISOControl)) {
            throw new IllegalArgumentException("Display name must be between 2 and 80 characters.");
        }
        return name;
    }

    public static String normalize(String address) {
        if (address == null) throw new IllegalArgumentException("Email is required.");
        String normalized = address.trim().toLowerCase(Locale.ROOT);
        if (normalized.length() > 254 || !normalized.matches("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$"))
            throw new IllegalArgumentException("Enter a valid email address.");
        return normalized;
    }
    private static byte[] digest(String text) {
        try { return MessageDigest.getInstance("SHA-256").digest(text.getBytes(StandardCharsets.UTF_8)); }
        catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }
    private static void prune(Map<String, Deque<Instant>> histories, Instant now) {
        histories.values().forEach(history -> {
            while (!history.isEmpty() && !history.getFirst().plusSeconds(3600).isAfter(now)) history.removeFirst();
        });
        histories.entrySet().removeIf(e -> e.getValue().isEmpty());
    }
    private static class Challenge {
        final String salt; final byte[] hash; final Instant expires; int attempts;
        Challenge(String salt, byte[] hash, Instant expires) { this.salt=salt; this.hash=hash; this.expires=expires; }
    }
    public static class RateLimitException extends IllegalArgumentException {
        public RateLimitException(String message) { super(message); }
    }
}
