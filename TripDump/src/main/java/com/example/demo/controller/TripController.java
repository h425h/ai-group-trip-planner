package com.example.demo.controller;

import com.example.demo.dto.AddInspirationRequest;
import com.example.demo.dto.CreateTripRequest;
import com.example.demo.dto.TripDetailResponse;
import com.example.demo.dto.UpdateStopRequest;
import com.example.demo.model.*;
import com.example.demo.service.*;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/trips")
@RequiredArgsConstructor
public class TripController {

    private final TripService tripService;
    private final VoteService voteService;
    private final ExpenseService expenseService;
    private final MembershipService membershipService;
    private final CalendarService calendarService;

    private Long getUserId(HttpSession session) {
        Long userId = (Long) session.getAttribute("userId");
        if (userId == null) throw new IllegalStateException("Not authenticated");
        return userId;
    }

    // --- Trip CRUD ---

    @GetMapping
    public ResponseEntity<?> listTrips(HttpSession session) {
        try {
            return ResponseEntity.ok(tripService.getTripsForUser(getUserId(session)));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping
    public ResponseEntity<?> createTrip(@RequestBody CreateTripRequest request, HttpSession session) {
        try {
            return ResponseEntity.ok(tripService.createTrip(request, getUserId(session)));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getTripDetail(@PathVariable Long id, HttpSession session) {
        try {
            TripDetailResponse detail = tripService.getTripDetail(id);
            Long userId = (Long) session.getAttribute("userId");
            if (userId != null) {
                voteService.populateVoteData(detail.getItinerary(), userId);
            }
            return ResponseEntity.ok(detail);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        }
    }

    @PutMapping("/{id}")
    public ResponseEntity<?> editTrip(@PathVariable Long id, @RequestBody Map<String, String> body, HttpSession session) {
        try {
            getUserId(session);
            Trip trip = tripService.editTrip(id, body.get("city"), body.get("title"),
                    body.get("dates"), body.get("budget"), body.get("status"));
            return ResponseEntity.ok(trip);
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        }
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<?> deleteTrip(@PathVariable Long id, HttpSession session) {
        try {
            tripService.deleteTrip(id, getUserId(session));
            return ResponseEntity.ok(Map.of("message", "Trip deleted"));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        }
    }

    // --- Inspirations ---

    @PostMapping("/{id}/inspirations")
    public ResponseEntity<?> addInspiration(@PathVariable Long id, @RequestBody AddInspirationRequest request, HttpSession session) {
        try {
            Inspiration insp = tripService.addInspiration(id, getUserId(session),
                    request.getType(), request.getContent(), request.getMetadata());
            return ResponseEntity.ok(insp);
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        }
    }

    // --- Itinerary ---

    @GetMapping("/{id}/itinerary")
    public ResponseEntity<?> getItinerary(@PathVariable Long id, @RequestParam(defaultValue = "1") int day, HttpSession session) {
        List<ItineraryStop> stops = tripService.getItinerary(id, day);
        Long userId = (Long) session.getAttribute("userId");
        if (userId != null) voteService.populateVoteData(stops, userId);
        return ResponseEntity.ok(stops);
    }

    @PostMapping("/{id}/itinerary/generate")
    public ResponseEntity<?> generateItinerary(@PathVariable Long id) {
        return ResponseEntity.ok(tripService.generateItinerary(id));
    }

    @PostMapping("/{id}/itinerary/propose")
    public ResponseEntity<?> proposeActivity(@PathVariable Long id, @RequestBody Map<String, String> body, HttpSession session) {
        try {
            Long userId = getUserId(session);
            ItineraryStop stop = tripService.proposeActivity(id, userId,
                    Integer.parseInt(body.getOrDefault("dayNumber", "1")),
                    body.get("time"), body.get("name"), body.get("note"),
                    body.get("category"));
            return ResponseEntity.ok(stop);
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        }
    }

    @PutMapping("/itinerary/{stopId}")
    public ResponseEntity<?> updateStop(@PathVariable Long stopId, @RequestBody UpdateStopRequest request) {
        return ResponseEntity.ok(tripService.updateStop(stopId, request.getTime(), request.getName(), request.getNote()));
    }

    @PutMapping("/itinerary/{stopId}/status")
    public ResponseEntity<?> setItemStatus(@PathVariable Long stopId, @RequestBody Map<String, String> body) {
        return ResponseEntity.ok(tripService.setItemStatus(stopId, body.get("status")));
    }

    @DeleteMapping("/itinerary/{stopId}")
    public ResponseEntity<?> deleteStop(@PathVariable Long stopId) {
        tripService.deleteStop(stopId);
        return ResponseEntity.ok(Map.of("message", "Deleted"));
    }

    // --- Voting ---

    @PostMapping("/itinerary/{itemId}/vote")
    public ResponseEntity<?> toggleVote(@PathVariable Long itemId, HttpSession session) {
        try {
            boolean voted = voteService.toggleVote(itemId, getUserId(session));
            return ResponseEntity.ok(Map.of("voted", voted, "count", voteService.getVoteCount(itemId)));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        }
    }

    // --- Members ---

    @PostMapping("/{id}/invite")
    public ResponseEntity<?> invite(@PathVariable Long id, @RequestBody Map<String, String> body, HttpSession session) {
        try {
            String email = body.get("email");
            if (email == null || email.isBlank()) return ResponseEntity.badRequest().body(Map.of("error", "Email required"));
            Invitation inv = tripService.inviteFriend(id, getUserId(session), email);
            return ResponseEntity.ok(inv);
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        }
    }

    @PutMapping("/{id}/members/{userId}/role")
    public ResponseEntity<?> changeRole(@PathVariable Long id, @PathVariable Long userId, @RequestBody Map<String, String> body, HttpSession session) {
        try {
            TripMember m = membershipService.changeRole(id, userId, body.get("role"), getUserId(session));
            return ResponseEntity.ok(m);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @DeleteMapping("/{id}/members/{userId}")
    public ResponseEntity<?> removeMember(@PathVariable Long id, @PathVariable Long userId, HttpSession session) {
        try {
            membershipService.removeMember(id, userId, getUserId(session));
            return ResponseEntity.ok(Map.of("message", "Member removed"));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/{id}/transfer-ownership")
    public ResponseEntity<?> transferOwnership(@PathVariable Long id, @RequestBody Map<String, Long> body, HttpSession session) {
        try {
            membershipService.transferOwnership(id, body.get("newOwnerId"), getUserId(session));
            return ResponseEntity.ok(Map.of("message", "Ownership transferred"));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/{id}/leave")
    public ResponseEntity<?> leaveTrip(@PathVariable Long id, HttpSession session) {
        try {
            membershipService.leaveTrip(id, getUserId(session));
            return ResponseEntity.ok(Map.of("message", "Left trip"));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @DeleteMapping("/invitations/{invId}")
    public ResponseEntity<?> revokeInvitation(@PathVariable Long invId, HttpSession session) {
        try {
            membershipService.revokeInvitation(invId, getUserId(session));
            return ResponseEntity.ok(Map.of("message", "Invitation revoked"));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    // --- Expenses ---

    @GetMapping("/{id}/expenses")
    public ResponseEntity<?> getExpenses(@PathVariable Long id) {
        return ResponseEntity.ok(expenseService.getBalances(id));
    }

    @PostMapping("/{id}/expenses")
    public ResponseEntity<?> addExpense(@PathVariable Long id, @RequestBody Map<String, String> body, HttpSession session) {
        try {
            Long userId = getUserId(session);
            Expense e = expenseService.addExpense(id, Long.parseLong(body.get("paidById")),
                    new BigDecimal(body.get("amount")), body.get("currency"),
                    body.get("category"), body.get("description"));
            return ResponseEntity.ok(e);
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @DeleteMapping("/expenses/{expenseId}")
    public ResponseEntity<?> deleteExpense(@PathVariable Long expenseId, HttpSession session) {
        try {
            getUserId(session);
            expenseService.deleteExpense(expenseId);
            return ResponseEntity.ok(Map.of("message", "Expense deleted"));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/expenses/shares/{shareId}/settle")
    public ResponseEntity<?> settleShare(@PathVariable Long shareId, HttpSession session) {
        try {
            getUserId(session);
            expenseService.settleShare(shareId);
            return ResponseEntity.ok(Map.of("message", "Settled"));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/{id}/toggle-owed")
    public ResponseEntity<?> toggleOwed(@PathVariable Long id) {
        return ResponseEntity.ok(tripService.toggleOwedCleared(id));
    }

    // --- Calendar Export ---

    @GetMapping("/{id}/calendar")
    public ResponseEntity<byte[]> exportCalendar(@PathVariable Long id, @RequestParam(required = false) Integer day) {
        String ics = calendarService.generateIcs(id, day);
        return ResponseEntity.ok()
                .header("Content-Type", "text/calendar")
                .header("Content-Disposition", "attachment; filename=trip-" + id + ".ics")
                .body(ics.getBytes());
    }
}
