package com.example.demo.controller;

import com.example.demo.dto.LoginRequest;
import com.example.demo.dto.SignupRequest;
import com.example.demo.dto.UpdateAccountRequest;
import com.example.demo.model.User;
import com.example.demo.service.AuthService;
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

    @PostMapping("/signup")
    public ResponseEntity<?> signup(@RequestBody SignupRequest request, HttpSession session) {
        try {
            User user = authService.signup(request);
            return ResponseEntity.ok(Map.of(
                    "message", "Account created. Please check the console for your verification code.",
                    "email", user.getEmail(),
                    "needsVerification", true
            ));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/verify")
    public ResponseEntity<?> verifyEmail(@RequestBody Map<String, String> body, HttpSession session) {
        try {
            String token = body.get("token");
            if (token == null || token.isBlank()) {
                return ResponseEntity.badRequest().body(Map.of("error", "Verification code is required"));
            }
            User user = authService.verifyEmail(token.trim().toUpperCase());
            session.setAttribute("userId", user.getId());
            return ResponseEntity.ok(user);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/verify")
    public ResponseEntity<String> verifyEmailGet(@RequestParam String token, HttpSession session) {
        try {
            User user = authService.verifyEmail(token.trim().toUpperCase());
            session.setAttribute("userId", user.getId());
            String html = """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                <meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
                <title>Email Verified - TripDump</title>
                <link rel="preconnect" href="https://fonts.googleapis.com">
                <link rel="preconnect" href="https://fonts.gstatic.com" crossorigin>
                <link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Inter:wght@400;600;700;800&display=swap">
                <style>
                body{margin:0;font-family:'Inter',system-ui,sans-serif;background:#fdfcf9;color:#1a1b1a;display:grid;place-items:center;min-height:100vh}
                .card{text-align:center;background:#fff;border-radius:20px;padding:60px 50px;box-shadow:0 4px 30px rgba(0,0,0,0.06);max-width:440px;width:90%}
                .icon{width:72px;height:72px;border-radius:50%;background:#e8f5e9;display:grid;place-items:center;margin:0 auto 24px;font-size:36px}
                h1{font-size:28px;font-weight:800;margin:0 0 12px}
                p{color:#73716a;line-height:1.6;margin:0 0 32px}
                a{display:inline-block;padding:14px 36px;background:linear-gradient(90deg,#ff6e4a,#ff9d5c);color:#fff;text-decoration:none;border-radius:12px;font-weight:700;font-size:15px;box-shadow:0 4px 14px rgba(255,110,74,0.25);transition:transform 0.2s}
                a:hover{transform:translateY(-1px);box-shadow:0 6px 18px rgba(255,110,74,0.35)}
                </style>
                </head>
                <body>
                <div class="card">
                  <div class="icon">&#10003;</div>
                  <h1>You're all verified!</h1>
                  <p>Your email has been confirmed. You're ready to start planning unforgettable trips with your crew.</p>
                  <a href="/">Sign in to TripDump</a>
                </div>
                </body>
                </html>
                """;
            return ResponseEntity.ok().header("Content-Type", "text/html").body(html);
        } catch (IllegalArgumentException e) {
            String html = """
                <!DOCTYPE html>
                <html lang="en">
                <head>
                <meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
                <title>Verification Failed - TripDump</title>
                <link rel="preconnect" href="https://fonts.googleapis.com">
                <link rel="preconnect" href="https://fonts.gstatic.com" crossorigin>
                <link rel="stylesheet" href="https://fonts.googleapis.com/css2?family=Inter:wght@400;600;700;800&display=swap">
                <style>
                body{margin:0;font-family:'Inter',system-ui,sans-serif;background:#fdfcf9;color:#1a1b1a;display:grid;place-items:center;min-height:100vh}
                .card{text-align:center;background:#fff;border-radius:20px;padding:60px 50px;box-shadow:0 4px 30px rgba(0,0,0,0.06);max-width:440px;width:90%%}
                .icon{width:72px;height:72px;border-radius:50%%;background:#fef2f2;display:grid;place-items:center;margin:0 auto 24px;font-size:36px}
                h1{font-size:28px;font-weight:800;margin:0 0 12px}
                p{color:#73716a;line-height:1.6;margin:0 0 32px}
                a{display:inline-block;padding:14px 36px;background:linear-gradient(90deg,#ff6e4a,#ff9d5c);color:#fff;text-decoration:none;border-radius:12px;font-weight:700;font-size:15px;box-shadow:0 4px 14px rgba(255,110,74,0.25);transition:transform 0.2s}
                a:hover{transform:translateY(-1px);box-shadow:0 6px 18px rgba(255,110,74,0.35)}
                </style>
                </head>
                <body>
                <div class="card">
                  <div class="icon">&#10007;</div>
                  <h1>Verification failed</h1>
                  <p>%s</p>
                  <a href="/">Back to TripDump</a>
                </div>
                </body>
                </html>
                """.formatted(e.getMessage());
            return ResponseEntity.badRequest().header("Content-Type", "text/html").body(html);
        }
    }

    @PostMapping("/resend-verification")
    public ResponseEntity<?> resendVerification(@RequestBody Map<String, String> body) {
        try {
            String email = body.get("email");
            if (email == null || email.isBlank()) {
                return ResponseEntity.badRequest().body(Map.of("error", "Email is required"));
            }
            authService.resendVerification(email);
            return ResponseEntity.ok(Map.of("message", "Verification code resent. Check the console."));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/login")
    public ResponseEntity<?> login(@RequestBody LoginRequest request, HttpSession session) {
        try {
            User user = authService.login(request);
            session.setAttribute("userId", user.getId());
            return ResponseEntity.ok(user);
        } catch (IllegalArgumentException e) {
            String msg = e.getMessage();
            if (msg.contains("verify your email")) {
                return ResponseEntity.status(403).body(Map.of(
                        "error", msg,
                        "needsVerification", true,
                        "email", request.getEmail()
                ));
            }
            return ResponseEntity.badRequest().body(Map.of("error", msg));
        }
    }

    @PostMapping("/logout")
    public ResponseEntity<?> logout(HttpSession session) {
        session.invalidate();
        return ResponseEntity.ok(Map.of("message", "Logged out"));
    }

    @GetMapping("/me")
    public ResponseEntity<?> me(HttpSession session) {
        Long userId = (Long) session.getAttribute("userId");
        if (userId == null) {
            return ResponseEntity.status(401).body(Map.of("error", "Not authenticated"));
        }
        try {
            User user = authService.getUser(userId);
            return ResponseEntity.ok(user);
        } catch (IllegalArgumentException e) {
            session.invalidate();
            return ResponseEntity.status(401).body(Map.of("error", "Not authenticated"));
        }
    }

    @PutMapping("/account")
    public ResponseEntity<?> updateAccount(@RequestBody UpdateAccountRequest request, HttpSession session) {
        Long userId = (Long) session.getAttribute("userId");
        if (userId == null) {
            return ResponseEntity.status(401).body(Map.of("error", "Not authenticated"));
        }
        try {
            User user = authService.updateAccount(userId, request);
            return ResponseEntity.ok(user);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @DeleteMapping("/account")
    public ResponseEntity<?> deleteAccount(HttpSession session) {
        Long userId = (Long) session.getAttribute("userId");
        if (userId == null) {
            return ResponseEntity.status(401).body(Map.of("error", "Not authenticated"));
        }
        try {
            authService.deleteAccount(userId);
            session.invalidate();
            return ResponseEntity.ok(Map.of("message", "Account deleted"));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }
}
