package com.example.demo.controller;

import com.example.demo.service.NotificationService;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@RequestMapping("/api/notifications")
@RequiredArgsConstructor
public class NotificationController {

    private final NotificationService notificationService;

    private Long getUserId(HttpSession session) {
        Long userId = (Long) session.getAttribute("userId");
        if (userId == null) throw new IllegalStateException("Not authenticated");
        return userId;
    }

    @GetMapping
    public ResponseEntity<?> getNotifications(HttpSession session) {
        try {
            Long userId = getUserId(session);
            return ResponseEntity.ok(Map.of(
                "notifications", notificationService.getNotifications(userId),
                "unreadCount", notificationService.getUnreadCount(userId)
            ));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/{notifId}/read")
    public ResponseEntity<?> markNotificationRead(@PathVariable Long notifId, HttpSession session) {
        try {
            notificationService.markRead(notifId, getUserId(session));
            return ResponseEntity.ok(Map.of("message", "Marked read"));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/read-all")
    public ResponseEntity<?> markAllRead(HttpSession session) {
        try {
            notificationService.markAllRead(getUserId(session));
            return ResponseEntity.ok(Map.of("message", "All marked read"));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        }
    }

    @DeleteMapping
    public ResponseEntity<?> clearAll(HttpSession session) {
        try {
            notificationService.clearAll(getUserId(session));
            return ResponseEntity.ok(Map.of("message", "All notifications cleared"));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        }
    }
}
