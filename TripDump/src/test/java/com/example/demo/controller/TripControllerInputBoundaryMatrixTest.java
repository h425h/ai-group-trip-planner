package com.example.demo.controller;

import com.example.demo.model.*;
import com.example.demo.repository.*;
import com.example.demo.service.*;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import java.time.Instant;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Request-body branches from the coverage XML, without a running web server. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TripControllerInputBoundaryMatrixTest {
    @Mock TripService trips;
    @Mock DayQuickActionService quick;
    @Mock VoteService votes;
    @Mock ExpenseService expenses;
    @Mock MembershipService memberships;
    @Mock CalendarService calendar;
    @Mock GeminiService ai;
    @Mock NotificationService notifications;
    @Mock ChatMessageRepository chat;
    @Mock UserRepository users;
    @Mock InvitationRepository invitations;
    @Mock TripMemberRepository members;
    @InjectMocks TripController controller;

    private HttpSession user() { HttpSession session = mock(HttpSession.class);
        when(session.getAttribute("userId")).thenReturn(42L);return session; }
    private static int status(org.springframework.http.ResponseEntity<?> response) { return response.getStatusCode().value(); }

    @Test void editRequestHonorsMissingFieldsOptionalLegValuesAndNonmapRows() {
        HttpSession session = user();
        assertEquals(200, status(controller.editTrip(5L, Map.of(), session)));
        Map<String,Object> noDefaults = new HashMap<>();
        noDefaults.put("legs", List.of(Map.of("city", "Kyoto"), "ignored", Map.of("city", "Osaka", "startDay", 2)));
        assertEquals(200, status(controller.editTrip(5L, noDefaults, session)));
        verify(trips).editTrip(eq(5L), isNull(), isNull(), isNull(), isNull(), isNull(), isNull(),
                isNull(), isNull(), isNull(), argThat(legs -> legs != null && legs.size() == 2
                        && legs.get(0).getStartDay() == 1 && legs.get(1).getEndDay() == 1));
        Map<String,Object> complete = new HashMap<>();
        for (String key : List.of("city", "title", "dates", "budget", "status", "imageUrl", "startDate", "endDate", "country"))
            complete.put(key, "Example");
        assertEquals(200, status(controller.editTrip(5L, complete, session)));
        assertEquals(400, status(controller.editTrip(5L, Map.of("legs", List.of(Map.of("city", "Kyoto", "endDay", "abc"))), session)));
        assertEquals(401, status(controller.editTrip(5L, Map.of(), mock(HttpSession.class))));
    }

    @Test void quickActionSelectionRejectsNonNumbersFractionsAndNonFiniteValues() {
        HttpSession session = user();
        assertEquals(400, status(controller.applyDayQuickAction(5L, Map.of(), session)));
        for (Object value : List.of("7", 7.5, Double.NaN, Double.POSITIVE_INFINITY)) {
            assertEquals(400, status(controller.applyDayQuickAction(5L, Map.of("selectedStopIds", List.of(value)), session)));
        }
        assertEquals(400, status(controller.applyDayQuickAction(5L, Map.of("selectedStopIds", List.of(7L)), session)));
        verify(quick, never()).apply(any(), anyLong(), anyLong(), anyString(), anyList());
    }

    @Test void applyConsumesPreviewOnceAndRequiresFreshReviewForRepeats() {
        HttpSession session = mock(HttpSession.class);
        when(session.getAttribute("userId")).thenReturn(42L);
        DayQuickActionService.Preview p = new DayQuickActionService.Preview("preview-1", 5L, 1, 42L,
                "walking", Instant.now(), List.of());
        when(session.getAttribute("dayQuickActionPreview")).thenReturn(p, null);
        when(quick.apply(eq(p), eq(5L), eq(42L), eq("preview-1"), eq(List.of(7L)))).thenReturn(List.of());
        Map<String,Object> data = Map.of("previewId", "preview-1", "selectedStopIds", List.of(7L));
        assertEquals(200, status(controller.applyDayQuickAction(5L, data, session)));
        verify(session).removeAttribute("dayQuickActionPreview");
        assertEquals(400, status(controller.applyDayQuickAction(5L, data, session)));
    }
}
