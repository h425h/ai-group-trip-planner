package com.example.demo.service;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class LoginAttemptLimiterTest {
    @Test void repeatedWrongPasswordsAreThrottledAndSuccessClearsAccountAttempts() {
        var limiter = new LoginAttemptLimiter();
        for (int i = 0; i < 8; i++) {
            limiter.check("person@example.com", "192.0.2.1");
            limiter.failed("person@example.com", "192.0.2.1");
        }
        assertThrows(LoginCodeService.RateLimitException.class,
                () -> limiter.check("PERSON@example.com", "192.0.2.1"));
        limiter.succeeded("person@example.com");
        assertDoesNotThrow(() -> limiter.check("person@example.com", "192.0.2.1"));
    }

    @Test void rotatingEmailsDoesNotBypassClientLimit() {
        var limiter = new LoginAttemptLimiter();
        for (int i = 0; i < 30; i++) {
            limiter.check("person" + i + "@example.com", "192.0.2.2");
            limiter.failed("person" + i + "@example.com", "192.0.2.2");
        }
        assertThrows(LoginCodeService.RateLimitException.class,
                () -> limiter.check("new@example.com", "192.0.2.2"));
    }
}
