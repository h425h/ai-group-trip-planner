package com.example.demo.controller;

import com.example.demo.config.CsrfTokenService;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequiredArgsConstructor
public class CsrfController {
    private final CsrfTokenService tokens;

    @GetMapping("/api/auth/csrf")
    public ResponseEntity<Map<String, String>> token(HttpSession session) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .body(Map.of("token", tokens.token(session)));
    }
}
