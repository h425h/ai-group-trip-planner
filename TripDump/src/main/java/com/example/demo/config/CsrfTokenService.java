package com.example.demo.config;

import jakarta.servlet.http.HttpSession;
import org.springframework.stereotype.Component;

import java.security.SecureRandom;
import java.util.Base64;

/** Synchronizer-token CSRF protection for TripDump's cookie-authenticated JSON API. */
@Component
public class CsrfTokenService {
    private static final String SESSION_ATTRIBUTE = "tripDumpCsrfToken";
    private final SecureRandom random = new SecureRandom();

    public String token(HttpSession session) {
        synchronized (session) {
            Object existing = session.getAttribute(SESSION_ATTRIBUTE);
            return existing instanceof String value ? value : rotate(session);
        }
    }

    public String rotate(HttpSession session) {
        synchronized (session) {
            byte[] bytes = new byte[32];
            random.nextBytes(bytes);
            String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
            session.setAttribute(SESSION_ATTRIBUTE, token);
            return token;
        }
    }

    public String existing(HttpSession session) {
        Object token = session.getAttribute(SESSION_ATTRIBUTE);
        return token instanceof String value ? value : null;
    }
}
