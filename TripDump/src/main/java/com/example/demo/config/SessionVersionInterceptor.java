package com.example.demo.config;

import com.example.demo.repository.UserRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/** Reject sessions authenticated before a password reset or password change. */
@Component
@RequiredArgsConstructor
public class SessionVersionInterceptor implements HandlerInterceptor {
    private final UserRepository users;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        // An expired signed-in session must not prevent signing in again.
        String route = request.getRequestURI();
        if (route.startsWith("/api/auth/login") || route.startsWith("/api/auth/code/")
                || route.startsWith("/api/auth/password/reset/") || route.equals("/api/auth/verify")
                || route.equals("/api/auth/signup") || route.equals("/api/auth/resend-verification")
                || route.equals("/api/auth/logout") || route.equals("/api/auth/csrf")) return true;
        HttpSession session = request.getSession(false);
        if (session == null || !(session.getAttribute("userId") instanceof Long userId)) return true;
        Object issuedVersion = session.getAttribute("sessionVersion");
        var user = users.findById(userId);
        long currentVersion = user.map(u -> u.getSessionVersion() == null ? 0L : u.getSessionVersion()).orElse(-1L);
        if (!(issuedVersion instanceof Long version) || version.longValue() != currentVersion) {
            session.invalidate();
            response.setStatus(401);
            response.setContentType("application/json");
            response.setHeader("Cache-Control", "no-store");
            response.getWriter().write("{\"error\":\"Your session has expired. Please sign in again.\"}");
            return false;
        }
        return true;
    }
}
