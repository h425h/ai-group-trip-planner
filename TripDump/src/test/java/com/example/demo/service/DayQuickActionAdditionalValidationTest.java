package com.example.demo.service;

import com.example.demo.model.*;
import com.example.demo.repository.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import tools.jackson.databind.ObjectMapper;
import java.time.Instant;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Exercises validation around unreviewed AI changes without writing on failure. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class DayQuickActionAdditionalValidationTest {
    @Mock TripRepository trips;
    @Mock TripMemberRepository members;
    @Mock ItineraryStopRepository stops;
    @Mock VoteRepository votes;
    @Mock GeminiService ai;
    @Spy ObjectMapper mapper = new ObjectMapper();
    @InjectMocks DayQuickActionService service;

    private ItineraryStop original() { return ItineraryStop.builder().id(7L).trip(Trip.builder().id(5L).build())
            .dayNumber(1).name("Boat tour").note("Outdoor").category("ACTIVITY").time("10:00")
            .duration(90).estimatedCostPerPerson(70.0).status("PROPOSED").source("AI").build(); }
    private void fixture() {
        when(members.findByTripIdAndUserId(5L, 42L))
                .thenReturn(Optional.of(TripMember.builder().role("EDITOR").build()));
        when(trips.findById(5L)).thenReturn(Optional.of(Trip.builder().id(5L).city("Sydney").budget("AUD").build()));
        when(stops.findByTripIdAndDayNumberOrderByOrderIndex(5L, 1)).thenReturn(List.of(original()));
        when(ai.isAvailable()).thenReturn(true);
    }
    private void response(String value) {
        when(ai.suggestDayQuickAction(any(), eq(1), any(), any(), any())).thenReturn(value);
    }

    @Test void rejectsInvalidDaysActionsAndEmptyPlannedDays() {
        fixture();
        assertThrows(IllegalArgumentException.class, () -> service.preview(5L, 0, 42L, "walking"));
        assertThrows(IllegalArgumentException.class, () -> service.preview(5L, 367, 42L, "walking"));
        assertThrows(IllegalArgumentException.class, () -> service.preview(5L, 1, 42L, "not-a-valid-action"));
        when(stops.findByTripIdAndDayNumberOrderByOrderIndex(5L, 1)).thenReturn(List.of());
        assertThrows(IllegalArgumentException.class, () -> service.preview(5L, 1, 42L, "walking"));
    }

    @Test void invalidAiResponsesNeverSaveChanges() {
        fixture();
        for (String json : List.of("not-json", "[]", "[{\"stopId\":999}]") ) {
            response(json);
            assertThrows(AiServiceException.class, () -> service.preview(5L, 1, 42L, "walking"));
        }
        verify(stops, never()).save(any());
        verify(stops, never()).saveAll(any());
    }

    @Test void cheaperAlternativesMustActuallyCostLess() {
        fixture();
        response("[{\"stopId\":7,\"name\":\"Same-price tour\",\"note\":\"No savings\","
                + "\"category\":\"ACTIVITY\",\"time\":\"11:00\",\"duration\":60,"
                + "\"estimatedCostPerPerson\":70}]");
        assertThrows(AiServiceException.class, () -> service.preview(5L, 1, 42L, "cheaper"));
        verify(stops, never()).saveAll(any());
    }

    @Test void reviewedWalkingSuggestionReplacesSameIdAndRemovesStaleAttribution() {
        fixture();
        ItineraryStop previous = original();
        previous.setInspiration(Inspiration.builder().id(9L).build());
        when(stops.findByTripIdAndDayNumberOrderByOrderIndex(5L, 1)).thenReturn(List.of(previous));
        when(stops.findById(7L)).thenReturn(Optional.of(previous));
        when(stops.saveAll(anyList())).thenAnswer(inv -> inv.getArgument(0));
        response("[{\"stopId\":7,\"name\":\"Nearby museum\",\"note\":\"Low walking\","
                + "\"category\":\"ACTIVITY\",\"time\":\"11:00\",\"duration\":60,"
                + "\"estimatedCostPerPerson\":20,\"latitude\":-33.8,\"longitude\":151.2}]");
        var preview = service.preview(5L, 1, 42L, "walking");
        assertEquals("Boat tour", previous.getName());
        var saved = service.apply(preview, 5L, 42L, preview.previewId(), List.of(7L));
        assertEquals("Nearby museum", saved.getFirst().getName());
        assertEquals("12:00", saved.getFirst().getEndTime());
        assertEquals("AI suggestion: Less walking", saved.getFirst().getAiReason());
        assertNull(saved.getFirst().getInspiration());
    }

    @Test void expiredPreviewIsRejectedBeforeAnyWrite() {
        fixture();
        response("[{\"stopId\":7,\"name\":\"Nearby museum\",\"note\":\"Indoor\","
                + "\"category\":\"ACTIVITY\",\"time\":\"11:00\",\"duration\":60,"
                + "\"estimatedCostPerPerson\":20}]");
        var p = service.preview(5L, 1, 42L, "walking");
        var expired = new DayQuickActionService.Preview(p.previewId(), 5L, 1, 42L,
                p.action(), Instant.now().minusSeconds(700), p.changes());
        assertThrows(IllegalArgumentException.class,
                () -> service.apply(expired, 5L, 42L, expired.previewId(), List.of(7L)));
        verify(stops, never()).saveAll(any());
    }
}
