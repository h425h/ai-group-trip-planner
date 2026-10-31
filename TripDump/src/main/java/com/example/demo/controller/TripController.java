package com.example.demo.controller;

import com.example.demo.dto.*;
import com.example.demo.model.*;
import com.example.demo.repository.*;
import com.example.demo.service.*;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.math.BigDecimal;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@RestController
@RequestMapping("/api/trips")
@RequiredArgsConstructor
public class TripController {

    private final TripService tripService;
    private final DayQuickActionService dayQuickActions;
    private final VoteService voteService;
    private final ExpenseService expenseService;
    private final MembershipService membershipService;
    private final CalendarService calendarService;
    private final GeminiService geminiService;
    private final NotificationService notificationService;
    private final ChatMessageRepository chatMessageRepository;
    private final UserRepository userRepository;
    private final InvitationRepository invitationRepository;
    private final TripMemberRepository tripMemberRepository;

    private Long getUserId(HttpSession session) {
        Long userId = (Long) session.getAttribute("userId");
        if (userId == null) throw new IllegalStateException("Not authenticated");
        return userId;
    }

    private void assertNotViewer(Long tripId, Long userId) {
        tripMemberRepository.findByTripIdAndUserId(tripId, userId).ifPresent(m -> {
            if ("VIEWER".equals(m.getRole())) {
                throw new IllegalStateException("Viewers cannot modify trip content");
            }
        });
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
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/{id}")
    public ResponseEntity<?> getTripDetail(@PathVariable Long id, HttpSession session) {
        try {
            Long userId = getUserId(session);
            TripDetailResponse detail = tripService.getTripDetail(id, userId);
            voteService.populateVoteData(detail.getItinerary(), userId);
            return ResponseEntity.ok(detail);
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.notFound().build();
        }
    }

    @PutMapping("/{id}")
    public ResponseEntity<?> editTrip(@PathVariable Long id, @RequestBody Map<String, Object> body, HttpSession session) {
        try {
            getUserId(session);
            String country = body.get("country") != null ? body.get("country").toString() : null;
            List<CreateTripRequest.LegInput> legs = null;
            Object legsObj = body.get("legs");
            if (legsObj instanceof List<?> legList) {
                legs = new ArrayList<>();
                for (Object lo : legList) {
                    if (lo instanceof Map<?, ?> lm) {
                        var leg = new CreateTripRequest.LegInput();
                        leg.setCity(lm.get("city") != null ? lm.get("city").toString() : "");
                        leg.setStartDay(lm.get("startDay") != null ? Integer.parseInt(lm.get("startDay").toString()) : 1);
                        leg.setEndDay(lm.get("endDay") != null ? Integer.parseInt(lm.get("endDay").toString()) : 1);
                        legs.add(leg);
                    }
                }
            }
            Trip trip = tripService.editTrip(id,
                    body.get("city") != null ? body.get("city").toString() : null,
                    body.get("title") != null ? body.get("title").toString() : null,
                    body.get("dates") != null ? body.get("dates").toString() : null,
                    body.get("budget") != null ? body.get("budget").toString() : null,
                    body.get("status") != null ? body.get("status").toString() : null,
                    body.get("imageUrl") != null ? body.get("imageUrl").toString() : null,
                    body.get("startDate") != null ? body.get("startDate").toString() : null,
                    body.get("endDate") != null ? body.get("endDate").toString() : null,
                    country, legs);
            return ResponseEntity.ok(trip);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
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
            Long userId = getUserId(session);
            assertNotViewer(id, userId);
            Inspiration insp = tripService.addInspiration(id, userId,
                    request.getType(), request.getContent(), request.getMetadata());
            return ResponseEntity.ok(insp);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/{id}/inspirations/smart")
    public ResponseEntity<?> smartAddInspiration(@PathVariable Long id, @RequestBody AddInspirationRequest request, HttpSession session) {
        try {
            Long userId = getUserId(session);
            assertNotViewer(id, userId);
            Map<String, Object> result = tripService.smartAddInspiration(id, userId,
                    request.getType(), request.getContent(), request.getMetadata());
            return ResponseEntity.ok(result);
        } catch (AiServiceException e) {
            return ResponseEntity.status(503).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        }
    }

    @DeleteMapping("/{id}/inspirations/{inspId}")
    public ResponseEntity<?> deleteInspiration(@PathVariable Long id, @PathVariable Long inspId, HttpSession session) {
        try {
            tripService.deleteInspiration(id, inspId, getUserId(session));
            return ResponseEntity.ok(Map.of("message", "Inspiration deleted"));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/{id}/inspirations/history")
    public ResponseEntity<?> getInspirationHistory(@PathVariable Long id, HttpSession session) {
        getUserId(session);
        return ResponseEntity.ok(tripService.getInspirationHistory(id));
    }

    // --- Itinerary ---

    @GetMapping("/{id}/itinerary")
    public ResponseEntity<?> getItinerary(@PathVariable Long id, @RequestParam(defaultValue = "1") int day, HttpSession session) {
        List<ItineraryStop> stops = tripService.getItinerary(id, day);
        Long userId = (Long) session.getAttribute("userId");
        if (userId != null) voteService.populateVoteData(stops, userId);
        return ResponseEntity.ok(stops);
    }

    @PostMapping("/{id}/inspirations/process-all")
    public ResponseEntity<?> processAllInspirations(@PathVariable Long id, HttpSession session) {
        try {
            Long userId = getUserId(session);
            assertNotViewer(id, userId);
            Map<String, Object> result = tripService.processAllInspirations(id);
            return ResponseEntity.ok(result);
        } catch (AiServiceException e) {
            return ResponseEntity.status(503).body(Map.of("error", e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/{id}/itinerary/add-batch")
    public ResponseEntity<?> addStopsBatch(@PathVariable Long id, @RequestBody List<Map<String, Object>> stops, HttpSession session) {
        try {
            Long userId = getUserId(session);
            assertNotViewer(id, userId);
            List<ItineraryStop> created = tripService.addStopsBatch(id, userId, stops);
            return ResponseEntity.ok(created);
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/{id}/itinerary/suggest-replacement")
    public ResponseEntity<?> suggestReplacement(@PathVariable Long id, @RequestBody Map<String, String> body, HttpSession session) {
        try {
            Long userId = getUserId(session);
            assertNotViewer(id, userId);
            Map<String, Object> suggestion = tripService.suggestReplacementWithoutSave(id,
                    body.get("name"), body.get("note"), body.get("category"),
                    body.get("time"), body.get("hint"), body.get("previouslyRejected"));
            return ResponseEntity.ok(suggestion);
        } catch (AiServiceException e) {
            return ResponseEntity.status(503).body(Map.of("error", e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/{id}/itinerary/quick-actions/preview")
    public ResponseEntity<?> previewDayQuickAction(@PathVariable Long id, @RequestBody Map<String, Object> body,
            HttpSession session) {
        try {
            Long userId = getUserId(session);
            int dayNumber = Integer.parseInt(String.valueOf(body.getOrDefault("dayNumber", "1")));
            String action = String.valueOf(body.getOrDefault("action", ""));
            DayQuickActionService.Preview preview = dayQuickActions.preview(id, dayNumber, userId, action);
            session.setAttribute("dayQuickActionPreview", preview);
            return ResponseEntity.ok(preview);
        } catch (AiServiceException e) {
            return ResponseEntity.status(503).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(403).body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/{id}/itinerary/quick-actions/apply")
    public ResponseEntity<?> applyDayQuickAction(@PathVariable Long id, @RequestBody Map<String, Object> body,
            HttpSession session) {
        try {
            Long userId = getUserId(session);
            String previewId = String.valueOf(body.getOrDefault("previewId", ""));
            if (!(body.get("selectedStopIds") instanceof List<?> raw))
                throw new IllegalArgumentException("Select the activities to update");
            List<Long> selected = new ArrayList<>();
            for (Object item : raw) {
                if (!(item instanceof Number n) || !Double.isFinite(n.doubleValue())
                        || n.doubleValue() != n.longValue())
                    throw new IllegalArgumentException("Invalid activity selection");
                selected.add(n.longValue());
            }
            DayQuickActionService.Preview preview;
            synchronized (session) {
                Object stored = session.getAttribute("dayQuickActionPreview");
                if (!(stored instanceof DayQuickActionService.Preview storedPreview))
                    throw new IllegalArgumentException("Preview expired. Generate a new suggestion.");
                preview = storedPreview;
                // Consume once; simultaneous apply requests cannot reuse the preview.
                session.removeAttribute("dayQuickActionPreview");
            }
            return ResponseEntity.ok(dayQuickActions.apply(preview, id, userId, previewId, selected));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(409).body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/{id}/itinerary/generate")
    public ResponseEntity<?> generateItinerary(@PathVariable Long id) {
        try {
            return ResponseEntity.ok(tripService.generateItinerary(id));
        } catch (AiServiceException e) {
            return ResponseEntity.status(503).body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/{id}/itinerary/fill-day")
    public ResponseEntity<?> fillDay(@PathVariable Long id, @RequestBody Map<String, String> body, HttpSession session) {
        try {
            Long userId = getUserId(session);
            assertNotViewer(id, userId);
            int dayNumber = Integer.parseInt(body.getOrDefault("dayNumber", "1"));
            String hint = body.get("hint");
            return ResponseEntity.ok(tripService.fillDay(id, dayNumber, hint));
        } catch (AiServiceException e) {
            return ResponseEntity.status(503).body(Map.of("error", e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/{id}/itinerary/{stopId}/replace")
    public ResponseEntity<?> replaceItineraryItem(@PathVariable Long id, @PathVariable Long stopId,
            @RequestBody Map<String, String> body, HttpSession session) {
        try {
            Long userId = getUserId(session);
            assertNotViewer(id, userId);
            String hint = body.get("hint");
            String previouslyRejected = body.get("previouslyRejected");
            ItineraryStop replaced = tripService.replaceItineraryItem(id, stopId, hint, previouslyRejected);
            return ResponseEntity.ok(replaced);
        } catch (AiServiceException e) {
            return ResponseEntity.status(503).body(Map.of("error", e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/{id}/itinerary/propose")
    public ResponseEntity<?> proposeActivity(@PathVariable Long id, @RequestBody Map<String, String> body, HttpSession session) {
        try {
            Long userId = getUserId(session);
            assertNotViewer(id, userId);
            String costStr = body.get("estimatedCostPerPerson");
            Double cost = (costStr != null && !costStr.isEmpty()) ? Double.parseDouble(costStr) : null;
            String latStr = body.get("latitude");
            String lngStr = body.get("longitude");
            Double lat = (latStr != null && !latStr.isEmpty()) ? Double.parseDouble(latStr) : null;
            Double lng = (lngStr != null && !lngStr.isEmpty()) ? Double.parseDouble(lngStr) : null;
            ItineraryStop stop = tripService.proposeActivity(id, userId,
                    Integer.parseInt(body.getOrDefault("dayNumber", "1")),
                    body.get("time"), body.get("name"), body.get("note"),
                    body.get("category"),
                    body.get("duration") != null && !body.get("duration").isEmpty() ? Integer.parseInt(body.get("duration")) : null,
                    cost, lat, lng);
            return ResponseEntity.ok(stop);
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        }
    }

    @PutMapping("/itinerary/{stopId}")
    public ResponseEntity<?> updateStop(@PathVariable Long stopId, @RequestBody UpdateStopRequest request) {
        return ResponseEntity.ok(tripService.updateStop(stopId, request.getTime(), request.getName(), request.getNote(), request.getCategory(), request.getDayNumber(), request.getDuration(), request.getEstimatedCostPerPerson(), Boolean.TRUE.equals(request.getClearEstimatedCostPerPerson())));
    }

    @PutMapping("/itinerary/{stopId}/status")
    public ResponseEntity<?> setItemStatus(@PathVariable Long stopId, @RequestBody Map<String, String> body, HttpSession session) {
        try {
            return ResponseEntity.ok(tripService.setItemStatus(stopId, body.get("status"), getUserId(session)));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(403).body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/{id}/itinerary/{stopId}/move")
    public ResponseEntity<?> moveStop(@PathVariable Long id, @PathVariable Long stopId,
            @RequestBody Map<String, String> body, HttpSession session) {
        try {
            return ResponseEntity.ok(tripService.moveStop(id, stopId, body.get("direction"), getUserId(session)));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(403).body(Map.of("error", e.getMessage()));
        }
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
            Long userId = getUserId(session);
            assertNotViewer(id, userId);
            String email = LoginCodeService.normalize(body.get("email"));
            String role = body.getOrDefault("role", "EDITOR");

            TripDetailResponse detail = tripService.getTripDetail(id, userId);
            int currentMembers = detail.getMembers().size();
            List<Invitation> allInvitations = detail.getInvitations();
            long pendingInvites = allInvitations == null ? 0 :
                    allInvitations.stream().filter(i -> "PENDING".equals(i.getStatus())).count();
            int groupSize = detail.getTrip().getGroupSize();
            boolean groupFull = (currentMembers + pendingInvites) >= groupSize;

            Invitation inv = tripService.inviteFriend(id, userId, email, role);
            Map<String, Object> result = new HashMap<>();
            result.put("id", inv.getId());
            result.put("email", inv.getEmail());
            result.put("status", inv.getStatus());
            result.put("createdAt", inv.getCreatedAt());
            if (groupFull) {
                result.put("warning", "This trip was set for " + groupSize + " travellers but already has " + currentMembers + " members. The invitation was still sent.");
            }
            return ResponseEntity.ok(result);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(403).body(Map.of("error", e.getMessage()));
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

    // --- Invitations (accept/decline/pending) ---

    @GetMapping("/invitations/pending")
    public ResponseEntity<?> getPendingInvitations(HttpSession session) {
        try {
            Long userId = getUserId(session);
            User user = userRepository.findById(userId)
                    .orElseThrow(() -> new IllegalStateException("User not found"));
            List<Invitation> invitations = invitationRepository.findByEmail(user.getEmail());
            List<Map<String, Object>> result = invitations.stream()
                    .filter(inv -> "PENDING".equals(inv.getStatus()))
                    .map(inv -> {
                        Map<String, Object> map = new HashMap<>();
                        map.put("id", inv.getId());
                        map.put("tripId", inv.getTrip().getId());
                        map.put("tripName", inv.getTrip().getCity());
                        map.put("invitedBy", inv.getInvitedBy() != null ? inv.getInvitedBy().getName() : "Unknown");
                        map.put("status", inv.getStatus());
                        map.put("createdAt", inv.getCreatedAt());
                        return map;
                    })
                    .toList();
            return ResponseEntity.ok(result);
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/invitations/{invId}/accept")
    public ResponseEntity<?> acceptInvitation(@PathVariable Long invId, HttpSession session) {
        try {
            Long userId = getUserId(session);
            User user = userRepository.findById(userId)
                    .orElseThrow(() -> new IllegalStateException("User not found"));
            Invitation inv = invitationRepository.findById(invId)
                    .orElseThrow(() -> new IllegalArgumentException("Invitation not found"));
            if (!inv.getEmail().equalsIgnoreCase(user.getEmail())) {
                return ResponseEntity.status(403).body(Map.of("error", "This invitation is not for you"));
            }
            inv.setStatus("ACCEPTED");
            invitationRepository.save(inv);

            if (!tripMemberRepository.existsByTripIdAndUserId(inv.getTrip().getId(), userId)) {
                String role = inv.getRole() != null ? inv.getRole() : "EDITOR";
                TripMember member = TripMember.builder()
                        .trip(inv.getTrip())
                        .user(user)
                        .role(role)
                        .build();
                tripMemberRepository.save(member);
            }
            return ResponseEntity.ok(Map.of("message", "Invitation accepted"));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/invitations/{invId}/decline")
    public ResponseEntity<?> declineInvitation(@PathVariable Long invId, HttpSession session) {
        try {
            Long userId = getUserId(session);
            User user = userRepository.findById(userId)
                    .orElseThrow(() -> new IllegalStateException("User not found"));
            Invitation inv = invitationRepository.findById(invId)
                    .orElseThrow(() -> new IllegalArgumentException("Invitation not found"));
            if (!inv.getEmail().equalsIgnoreCase(user.getEmail())) {
                return ResponseEntity.status(403).body(Map.of("error", "This invitation is not for you"));
            }
            inv.setStatus("DECLINED");
            invitationRepository.save(inv);
            return ResponseEntity.ok(Map.of("message", "Invitation declined"));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        }
    }

    // --- Expenses ---

    @GetMapping("/{id}/expenses")
    public ResponseEntity<?> getExpenses(@PathVariable Long id) {
        return ResponseEntity.ok(expenseService.getBalances(id));
    }

    @PostMapping("/{id}/expenses")
    public ResponseEntity<?> addExpense(@PathVariable Long id, @RequestBody Map<String, Object> body, HttpSession session) {
        try {
            Long userId = getUserId(session);
            assertNotViewer(id, userId);
            List<Long> splitAmong = null;
            Object splitObj = body.get("splitAmong");
            if (splitObj instanceof List<?> list) {
                splitAmong = list.stream().map(o -> Long.parseLong(o.toString())).toList();
            } else if (splitObj instanceof String s && !s.isBlank()) {
                splitAmong = Arrays.stream(s.split(",")).map(String::trim).map(Long::parseLong).toList();
            }
            List<CustomShareInput> customShares = null;
            if (body.containsKey("customShares")) {
                if (!(body.get("customShares") instanceof List<?> rawShares)) {
                    throw new IllegalArgumentException("customShares must be a list");
                }
                customShares = new ArrayList<>();
                for (Object value : rawShares) {
                    if (!(value instanceof Map<?, ?> entry) || entry.get("userId") == null || entry.get("amount") == null) {
                        throw new IllegalArgumentException("Each custom share needs a userId and amount");
                    }
                    customShares.add(new CustomShareInput(Long.valueOf(entry.get("userId").toString()),
                            new BigDecimal(entry.get("amount").toString())));
                }
            }
            Expense e = expenseService.addExpense(id, Long.parseLong(body.get("paidById").toString()),
                    new BigDecimal(body.get("amount").toString()), (String) body.get("currency"),
                    (String) body.get("category"), (String) body.get("description"), splitAmong, customShares);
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

    // Legacy endpoint: flipping a share's settled flag never updated the balances.
    // Do not claim a settlement occurred when no repayment was recorded. The Budget
    // page uses POST /{id}/expenses with category SETTLEMENT to update the ledger.
    @PostMapping("/expenses/shares/{shareId}/settle")
    public ResponseEntity<?> settleShare(@PathVariable Long shareId, HttpSession session) {
        try {
            getUserId(session);
            return ResponseEntity.status(410).body(Map.of("error",
                    "Mark-as-settled is no longer supported. Use Record a Payment to update balances."));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/{id}/toggle-owed")
    public ResponseEntity<?> toggleOwed(@PathVariable Long id) {
        return ResponseEntity.ok(tripService.toggleOwedCleared(id));
    }

    // --- AI Status & Provider ---

    @GetMapping("/ai/status")
    public ResponseEntity<?> aiStatus() {
        return ResponseEntity.ok(Map.of(
            "available", geminiService.isAvailable(),
            "provider", geminiService.getProvider(),
            "model", geminiService.getModel(),
            "openaiAvailable", geminiService.isOpenAiAvailable(),
            "geminiAvailable", geminiService.isGeminiAvailable(),
            "groqAvailable", geminiService.isGroqAvailable()
        ));
    }

    @PutMapping("/ai/provider")
    public ResponseEntity<?> setAiProvider(@RequestBody Map<String, String> body, HttpSession session) {
        try {
            getUserId(session);
            String provider = body.get("provider");
            geminiService.setProvider(provider);
            return ResponseEntity.ok(Map.of(
                "provider", geminiService.getProvider(),
                "model", geminiService.getModel(),
                "available", geminiService.isAvailable()
            ));
        } catch (IllegalStateException | IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    // --- Chat ---

    @GetMapping("/{id}/chat")
    public ResponseEntity<?> getChatMessages(@PathVariable Long id, HttpSession session) {
        try {
            getUserId(session);
            List<ChatMessage> msgs = chatMessageRepository.findByTripIdOrderByCreatedAtAsc(id);
            Map<Long, User> userCache = new HashMap<>();
            for (ChatMessage msg : msgs) {
                User sender = userCache.computeIfAbsent(msg.getSenderId(),
                        uid -> userRepository.findById(uid).orElse(null));
                if (sender != null) {
                    msg.setSenderProfilePicture(sender.getProfilePicture());
                    msg.setSenderAvatarColor(sender.getAvatarColor());
                }
            }
            return ResponseEntity.ok(msgs);
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/{id}/chat")
    public ResponseEntity<?> sendChatMessage(@PathVariable Long id, @RequestBody Map<String, String> body, HttpSession session) {
        try {
            Long userId = getUserId(session);
            String content = body.get("content");
            if (content == null || content.isBlank()) {
                return ResponseEntity.badRequest().body(Map.of("error", "Message cannot be empty"));
            }
            User user = userRepository.findById(userId)
                    .orElseThrow(() -> new IllegalStateException("User not found"));
            Trip trip = tripService.getTripDetail(id, userId).getTrip();
            ChatMessage msg = ChatMessage.builder()
                    .trip(trip)
                    .senderId(userId)
                    .senderName(user.getName())
                    .content(content)
                    .build();
            msg = chatMessageRepository.save(msg);
            msg.setSenderProfilePicture(user.getProfilePicture());
            msg.setSenderAvatarColor(user.getAvatarColor());

            Matcher mentionMatcher = Pattern.compile("@(\\w[\\w ]*?)(?=\\s|$|[,;.!?])").matcher(content);
            List<TripMember> members = tripMemberRepository.findByTripId(id);
            Set<Long> notified = new HashSet<>();
            while (mentionMatcher.find()) {
                String mentioned = mentionMatcher.group(1).trim();
                for (TripMember m : members) {
                    if (m.getUser().getName().equalsIgnoreCase(mentioned) && !m.getUser().getId().equals(userId) && notified.add(m.getUser().getId())) {
                        notificationService.notifyUser(m.getUser(), trip, "CHAT_MENTION",
                                user.getName() + " mentioned you in " + trip.getCity() + " chat");
                    }
                }
            }

            return ResponseEntity.ok(msg);
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        }
    }

    // --- AI Travel Tips ---

    @PostMapping("/{id}/travel-tips")
    public ResponseEntity<?> getTravelTips(@PathVariable Long id, HttpSession session) {
        try {
            getUserId(session);
            TripDetailResponse detail = tripService.getTripDetail(id, getUserId(session));
            String tips = geminiService.generateTravelTips(detail.getTrip().getCity(), detail.getTrip().getCountry());
            if (tips == null) return ResponseEntity.status(503).body(Map.of("error", "AI is not available"));
            return ResponseEntity.ok(Map.of("tips", tips));
        } catch (AiServiceException e) {
            return ResponseEntity.status(503).body(Map.of("error", e.getMessage()));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        }
    }

    // --- Weather Forecast ---

    @GetMapping("/{id}/weather")
    public ResponseEntity<?> getWeather(@PathVariable Long id, HttpSession session) {
        try {
            getUserId(session);
            TripDetailResponse detail = tripService.getTripDetail(id, getUserId(session));
            Trip trip = detail.getTrip();
            if (trip.getRawStartDate() == null || trip.getRawEndDate() == null) {
                return ResponseEntity.ok(Map.of("available", false, "reason", "Set specific start and end dates to see weather forecasts"));
            }
            String geocodeUrl = "https://geocoding-api.open-meteo.com/v1/search?name=" +
                    java.net.URLEncoder.encode(trip.getCity(), java.nio.charset.StandardCharsets.UTF_8) + "&count=1";
            HttpClient client = HttpClient.newHttpClient();
            HttpResponse<String> geoRes = client.send(
                    HttpRequest.newBuilder().uri(URI.create(geocodeUrl)).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            tools.jackson.databind.ObjectMapper om = new tools.jackson.databind.ObjectMapper();
            tools.jackson.databind.JsonNode geoJson = om.readTree(geoRes.body());
            tools.jackson.databind.JsonNode results = geoJson.get("results");
            if (results == null || results.isEmpty()) {
                return ResponseEntity.ok(Map.of("available", false, "reason", "Could not find location"));
            }
            double lat = results.get(0).get("latitude").doubleValue();
            double lon = results.get(0).get("longitude").doubleValue();
            java.time.LocalDate today = java.time.LocalDate.now();
            java.time.LocalDate tripStart = java.time.LocalDate.parse(trip.getRawStartDate());
            java.time.LocalDate tripEnd = java.time.LocalDate.parse(trip.getRawEndDate());
            java.time.LocalDate maxForecast = today.plusDays(16);

            java.util.List<String> allTimes = new java.util.ArrayList<>();
            java.util.List<Double> allMaxTemps = new java.util.ArrayList<>();
            java.util.List<Double> allMinTemps = new java.util.ArrayList<>();
            java.util.List<Integer> allRain = new java.util.ArrayList<>();
            java.util.List<Integer> allWc = new java.util.ArrayList<>();

            // Fetch historical data for past days
            java.time.LocalDate yesterday = today.minusDays(1);
            if (tripStart.isBefore(today)) {
                java.time.LocalDate histEnd = tripEnd.isBefore(yesterday) ? tripEnd : yesterday;
                if (!tripStart.isAfter(histEnd)) {
                    String histUrl = "https://archive-api.open-meteo.com/v1/archive?latitude=" + lat + "&longitude=" + lon +
                            "&daily=temperature_2m_max,temperature_2m_min,precipitation_sum,weather_code" +
                            "&start_date=" + tripStart + "&end_date=" + histEnd + "&timezone=auto";
                    HttpResponse<String> histRes = client.send(
                            HttpRequest.newBuilder().uri(URI.create(histUrl)).GET().build(),
                            HttpResponse.BodyHandlers.ofString());
                    tools.jackson.databind.JsonNode histJson = om.readTree(histRes.body());
                    tools.jackson.databind.JsonNode histDaily = histJson.get("daily");
                    if (histDaily != null && histDaily.get("time") != null) {
                        for (int i = 0; i < histDaily.get("time").size(); i++) {
                            allTimes.add(histDaily.get("time").get(i).textValue());
                            allMaxTemps.add(histDaily.get("temperature_2m_max").get(i).isNull() ? 0.0 : histDaily.get("temperature_2m_max").get(i).doubleValue());
                            allMinTemps.add(histDaily.get("temperature_2m_min").get(i).isNull() ? 0.0 : histDaily.get("temperature_2m_min").get(i).doubleValue());
                            allRain.add(0);
                            allWc.add(histDaily.get("weather_code").get(i).isNull() ? 0 : histDaily.get("weather_code").get(i).intValue());
                        }
                    }
                }
            }

            // Fetch forecast data for today onward
            java.time.LocalDate forecastStart = tripStart.isBefore(today) ? today : tripStart;
            java.time.LocalDate forecastEnd = tripEnd.isAfter(maxForecast) ? maxForecast : tripEnd;
            if (!forecastStart.isAfter(forecastEnd)) {
                String weatherUrl = "https://api.open-meteo.com/v1/forecast?latitude=" + lat + "&longitude=" + lon +
                        "&daily=temperature_2m_max,temperature_2m_min,precipitation_probability_max,weathercode" +
                        "&start_date=" + forecastStart + "&end_date=" + forecastEnd + "&timezone=auto";
                HttpResponse<String> wxRes = client.send(
                        HttpRequest.newBuilder().uri(URI.create(weatherUrl)).GET().build(),
                        HttpResponse.BodyHandlers.ofString());
                tools.jackson.databind.JsonNode wxJson = om.readTree(wxRes.body());
                tools.jackson.databind.JsonNode wxDaily = wxJson.get("daily");
                if (wxDaily != null && wxDaily.get("time") != null) {
                    for (int i = 0; i < wxDaily.get("time").size(); i++) {
                        allTimes.add(wxDaily.get("time").get(i).textValue());
                        allMaxTemps.add(wxDaily.get("temperature_2m_max").get(i).isNull() ? 0.0 : wxDaily.get("temperature_2m_max").get(i).doubleValue());
                        allMinTemps.add(wxDaily.get("temperature_2m_min").get(i).isNull() ? 0.0 : wxDaily.get("temperature_2m_min").get(i).doubleValue());
                        allRain.add(wxDaily.get("precipitation_probability_max").get(i).isNull() ? 0 : wxDaily.get("precipitation_probability_max").get(i).intValue());
                        allWc.add(wxDaily.get("weathercode").get(i).isNull() ? 0 : wxDaily.get("weathercode").get(i).intValue());
                    }
                }
            }

            if (allTimes.isEmpty()) {
                return ResponseEntity.ok(Map.of("available", false, "reason", "No weather data available for these dates"));
            }

            Map<String, Object> weatherData = new java.util.HashMap<>();
            weatherData.put("available", true);
            weatherData.put("tripStartDate", trip.getRawStartDate());
            weatherData.put("daily", Map.of(
                "time", allTimes,
                "temperature_2m_max", allMaxTemps,
                "temperature_2m_min", allMinTemps,
                "precipitation_probability_max", allRain,
                "weathercode", allWc
            ));
            return ResponseEntity.ok(weatherData);
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        } catch (Exception e) {
            return ResponseEntity.ok(Map.of("available", false, "reason", "Weather data unavailable"));
        }
    }

    // --- Calendar Export ---

    @GetMapping("/{id}/calendar")
    public ResponseEntity<?> exportCalendar(@PathVariable Long id, @RequestParam(required = false) Integer day) {
        try {
            String ics = calendarService.generateIcs(id, day);
            return ResponseEntity.ok()
                    .header("Content-Type", "text/calendar; charset=UTF-8")
                    .header("Content-Disposition", "attachment; filename=trip-" + id + ".ics")
                    .body(ics.getBytes(java.nio.charset.StandardCharsets.UTF_8));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/scrape-link")
    public ResponseEntity<?> scrapeLink(@RequestBody Map<String, String> body) {
        String url = body.get("url");
        if (url == null || url.isBlank()) return ResponseEntity.badRequest().body(Map.of("error", "No URL"));
        try {
            org.jsoup.nodes.Document doc = org.jsoup.Jsoup.connect(url)
                    .userAgent("Mozilla/5.0 (compatible; TripDump/1.0)")
                    .timeout(8000)
                    .get();
            String title = doc.title();
            String description = "";
            org.jsoup.nodes.Element metaDesc = doc.selectFirst("meta[name=description]");
            if (metaDesc != null) description = metaDesc.attr("content");
            if (description.isBlank()) {
                org.jsoup.nodes.Element ogDesc = doc.selectFirst("meta[property=og:description]");
                if (ogDesc != null) description = ogDesc.attr("content");
            }
            String bodyText = doc.body() != null ? doc.body().text() : "";
            if (bodyText.length() > 1000) bodyText = bodyText.substring(0, 1000);
            return ResponseEntity.ok(Map.of(
                    "title", title != null ? title : "",
                    "description", description,
                    "text", bodyText
            ));
        } catch (Exception e) {
            return ResponseEntity.ok(Map.of("title", "", "description", "", "text", "", "error", "Could not fetch page"));
        }
    }

    @PostMapping("/inspirations/clear-history")
    public ResponseEntity<?> clearInspirationHistory(@RequestBody Map<String, String> body, HttpSession session) {
        try {
            Long userId = getUserId(session);
            Long tripId = Long.parseLong(body.get("tripId"));
            var membership = tripMemberRepository.findByTripIdAndUserId(tripId, userId);
            if (membership.isEmpty()) {
                return ResponseEntity.status(403).body(Map.of("error", "You are not a member of this trip."));
            }
            if ("VIEWER".equals(membership.get().getRole())) {
                return ResponseEntity.status(403).body(Map.of("error", "View-only members cannot clear inspiration history."));
            }
            tripService.clearInspirationHistory(tripId);
            return ResponseEntity.ok(Map.of("message", "History cleared"));
        } catch (IllegalStateException e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "Invalid trip identifier."));
        }
    }
}
