package com.example.demo.controller;

import com.example.demo.dto.*;
import com.example.demo.config.CsrfTokenService;
import com.example.demo.model.User;
import com.example.demo.service.AuthService;
import com.example.demo.service.LoginCodeService;
import com.example.demo.service.LoginAttemptLimiter;
import com.example.demo.service.PasswordResetService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {
    private final AuthService authService;
    private final LoginCodeService loginCodes;
    private final PasswordResetService passwordResets;
    private final CsrfTokenService csrfTokens;
    private final LoginAttemptLimiter loginAttempts;

    private ResponseEntity<User> signedIn(User user, HttpServletRequest request) {
        request.getSession();
        request.changeSessionId();
        HttpSession session = request.getSession();
        session.setAttribute("userId", user.getId());
        session.setAttribute("sessionVersion", user.getSessionVersion() == null ? 0L : user.getSessionVersion());
        // Rotate the CSRF token at authentication, including for email-code logins.
        return ResponseEntity.ok().header("X-CSRF-Token", csrfTokens.rotate(session)).body(user);
    }

    @PostMapping("/code/request")
    public ResponseEntity<?> requestCode(@RequestBody Map<String, String> body, HttpServletRequest request) {
        loginCodes.requestCode(body.get("email"), request.getRemoteAddr());
        return ResponseEntity.ok(Map.of("message", "Check your inbox for your sign-in code.", "expiresIn", 600, "retryAfter", 60));
    }

    @PostMapping("/code/verify")
    public ResponseEntity<?> verifyCode(@RequestBody Map<String, String> body, HttpServletRequest request) {
        return signedIn(loginCodes.verifyCode(body.get("email"), body.get("code"), false, body.get("name")), request);
    }

    @PostMapping("/signup")
    public ResponseEntity<?> signup(@RequestBody SignupRequest body, HttpServletRequest request) {
        User user = authService.signup(body);
        loginCodes.requestCode(user.getEmail(), request.getRemoteAddr());
        request.getSession().setAttribute("pendingSignupEmail", user.getEmail());
        return ResponseEntity.ok(Map.of("message", "Check your email for your verification code.", "email", user.getEmail(), "needsVerification", true));
    }

    @PostMapping("/verify")
    public ResponseEntity<?> verifyEmail(@RequestBody Map<String, String> body, HttpServletRequest request) {
        String email = LoginCodeService.normalize(body.get("email"));
        boolean signupSession = email.equals(request.getSession().getAttribute("pendingSignupEmail"));
        User user = loginCodes.verifyCode(email, body.get("token"), signupSession);
        request.getSession().removeAttribute("pendingSignupEmail");
        return signedIn(user, request);
    }

    @PostMapping("/resend-verification")
    public ResponseEntity<?> resendVerification(@RequestBody Map<String, String> body, HttpServletRequest request) {
        return requestCode(body, request);
    }

    @PostMapping("/password/reset/request")
    public ResponseEntity<?> requestPasswordReset(@RequestBody Map<String, String> body, HttpServletRequest request) {
        passwordResets.requestReset(body.get("email"), request.getRemoteAddr());
        return ResponseEntity.ok(Map.of("message", "If this email has an account, a reset code has been sent.", "expiresIn", 600));
    }

    @PostMapping("/password/reset/confirm")
    public ResponseEntity<?> confirmPasswordReset(@RequestBody Map<String, String> body) {
        passwordResets.resetPassword(body.get("email"), body.get("code"), body.get("password"));
        return ResponseEntity.ok(Map.of("message", "Password updated. Sign in with your new password."));
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody LoginRequest body, HttpServletRequest request) {
        loginAttempts.check(body.getEmail(), request.getRemoteAddr());
        try {
            User user = authService.login(body);
            loginAttempts.succeeded(body.getEmail());
            return signedIn(user, request);
        } catch (IllegalArgumentException e) {
            loginAttempts.failed(body.getEmail(), request.getRemoteAddr());
            if (e.getMessage().contains("verify your email"))
                return ResponseEntity.status(403).body(Map.of("error", e.getMessage(), "needsVerification", true, "email", body.getEmail()));
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/logout")
    public ResponseEntity<?> logout(HttpSession session) {
        session.invalidate();
        return ResponseEntity.ok(Map.of("message", "Logged out"));
    }

    @GetMapping("/me")
    public ResponseEntity<?> me(HttpSession session) {
        Long id = (Long) session.getAttribute("userId");
        if (id == null) return ResponseEntity.status(401).body(Map.of("error", "Not authenticated"));
        try { return ResponseEntity.ok(authService.getUser(id)); }
        catch (IllegalArgumentException e) {
            session.invalidate();
            return ResponseEntity.status(401).body(Map.of("error", "Not authenticated"));
        }
    }

    @PutMapping("/account")
    public ResponseEntity<?> updateAccount(@RequestBody UpdateAccountRequest body, HttpSession session) {
        Long id = (Long) session.getAttribute("userId");
        if (id == null) return ResponseEntity.status(401).body(Map.of("error", "Not authenticated"));
        return ResponseEntity.ok(authService.updateAccount(id, body));
    }

    @DeleteMapping("/account")
    public ResponseEntity<?> deleteAccount(HttpSession session) {
        Long id = (Long) session.getAttribute("userId");
        if (id == null) return ResponseEntity.status(401).body(Map.of("error", "Not authenticated"));
        authService.deleteAccount(id);
        session.invalidate();
        return ResponseEntity.ok(Map.of("message", "Account deleted"));
    }

    @ExceptionHandler(LoginCodeService.RateLimitException.class)
    public ResponseEntity<?> rateLimit(LoginCodeService.RateLimitException e) {
        return ResponseEntity.status(429).header("Retry-After", "60").body(Map.of("error", e.getMessage()));
    }
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<?> badRequest(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
    }
    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<?> serviceUnavailable(IllegalStateException e) {
        return ResponseEntity.status(503).body(Map.of("error", e.getMessage()));
    }
}
