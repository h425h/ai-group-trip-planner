package com.example.demo.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** Reject unsafe API requests that lack the session's CSRF token. */
@Component
@RequiredArgsConstructor
public class CsrfInterceptor implements HandlerInterceptor {
    private final CsrfTokenService tokens;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        String method = request.getMethod();
        if ("GET".equals(method) || "HEAD".equals(method) || "OPTIONS".equals(method)) return true;
        // Modern browsers send Fetch Metadata. Block cross-site/same-site writes as an additional layer.
        String site = request.getHeader("Sec-Fetch-Site");
        if ("cross-site".equalsIgnoreCase(site) || "same-site".equalsIgnoreCase(site)) {
            return deny(response);
        }
        HttpSession session = request.getSession(false);
        String expected = session == null ? null : tokens.existing(session);
        String supplied = request.getHeader("X-CSRF-Token");
        if (expected == null || supplied == null || !MessageDigest.isEqual(
                expected.getBytes(StandardCharsets.UTF_8), supplied.getBytes(StandardCharsets.UTF_8))) {
            return deny(response);
        }
        return true;
    }

    private static boolean deny(HttpServletResponse response) throws Exception {
        response.setStatus(403);
        response.setContentType("application/json");
        response.setHeader("Cache-Control", "no-store");
        response.getWriter().write("{\"error\":\"Security token missing or expired. Reload TripDump and try again.\"}");
        return false;
    }
}
