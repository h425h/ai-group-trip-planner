package com.example.demo.controller;

import com.example.demo.service.FriendshipService;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
@RequestMapping("/api/friends")
@RequiredArgsConstructor
public class FriendshipController {

    private final FriendshipService friendshipService;

    private Long getUserId(HttpSession session) {
        Long userId = (Long) session.getAttribute("userId");
        if (userId == null) throw new IllegalStateException("Not authenticated");
        return userId;
    }

    @GetMapping
    public ResponseEntity<?> getFriends(HttpSession session) {
        try {
            Long uid = getUserId(session);
            return ResponseEntity.ok(Map.of(
                "friends", friendshipService.getFriends(uid),
                "pendingReceived", friendshipService.getPendingReceived(uid),
                "pendingSent", friendshipService.getPendingSent(uid)
            ));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/request")
    public ResponseEntity<?> sendRequest(@RequestBody Map<String, String> body, HttpSession session) {
        try {
            Long uid = getUserId(session);
            String email = body.get("email");
            if (email == null || email.isBlank()) {
                return ResponseEntity.badRequest().body(Map.of("error", "Email is required"));
            }
            var f = friendshipService.sendRequest(uid, email.trim());
            return ResponseEntity.ok(Map.of("message", "ACCEPTED".equals(f.getStatus()) ? "You are now friends!" : "Friend request sent", "status", f.getStatus()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/{id}/accept")
    public ResponseEntity<?> acceptRequest(@PathVariable Long id, HttpSession session) {
        try {
            friendshipService.acceptRequest(id, getUserId(session));
            return ResponseEntity.ok(Map.of("message", "Friend request accepted"));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/{id}/decline")
    public ResponseEntity<?> declineRequest(@PathVariable Long id, HttpSession session) {
        try {
            friendshipService.declineRequest(id, getUserId(session));
            return ResponseEntity.ok(Map.of("message", "Friend request declined"));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> removeFriend(@PathVariable Long id, HttpSession session) {
        try {
            friendshipService.removeFriend(id, getUserId(session));
            return ResponseEntity.ok(Map.of("message", "Friend removed"));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/{id}/cancel")
    public ResponseEntity<?> cancelRequest(@PathVariable Long id, HttpSession session) {
        try {
            friendshipService.cancelRequest(id, getUserId(session));
            return ResponseEntity.ok(Map.of("message", "Request cancelled"));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/search")
    public ResponseEntity<?> searchUsers(@RequestParam String q, HttpSession session) {
        try {
            return ResponseEntity.ok(friendshipService.searchUsers(q, getUserId(session)));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        }
    }
}
