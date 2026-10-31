package com.example.demo.service;

import com.example.demo.model.*;
import com.example.demo.repository.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class DayQuickActionServiceTest {
    @Mock TripRepository trips;
    @Mock TripMemberRepository members;
    @Mock ItineraryStopRepository stops;
    @Mock VoteRepository votes;
    @Mock GeminiService ai;
    @Spy ObjectMapper mapper = new ObjectMapper();
    @InjectMocks DayQuickActionService service;

    private Trip trip() { return Trip.builder().id(7L).city("Sydney").budget("AUD 500").build(); }
    private ItineraryStop stop(long id, String name, String status) {
        return ItineraryStop.builder().id(id).trip(trip()).dayNumber(1).orderIndex((int) id)
                .name(name).category("ACTIVITY").time("10:00").duration(60)
                .note("Original").source("AI").status(status).estimatedCostPerPerson(60.0).build();
    }
    private void editor() {
        when(members.findByTripIdAndUserId(7L, 9L))
                .thenReturn(Optional.of(TripMember.builder().role("EDITOR").build()));
    }
    private void aiResult(long id) {
        when(ai.isAvailable()).thenReturn(true);
        when(ai.suggestDayQuickAction(anyString(), eq(1), anyString(), anyString(), anyString()))
                .thenReturn("[{\"stopId\":" + id + ",\"name\":\"Local museum\",\"note\":\"More affordable\","
                        + "\"category\":\"ACTIVITY\",\"time\":\"11:00\",\"duration\":90,"
                        + "\"estimatedCostPerPerson\":20,\"latitude\":null,\"longitude\":null}]");
    }

    @Test
    void previewDoesNotSaveAndApplyUpdatesExistingIdWithoutAddingStops() {
        editor();
        ItineraryStop proposed = stop(15, "Expensive attraction", "PROPOSED");
        ItineraryStop confirmed = stop(16, "Confirmed dinner", "CONFIRMED");
        when(trips.findById(7L)).thenReturn(Optional.of(trip()));
        when(stops.findByTripIdAndDayNumberOrderByOrderIndex(7L, 1))
                .thenReturn(List.of(proposed, confirmed));
        aiResult(15L);
        DayQuickActionService.Preview preview = service.preview(7L, 1, 9L, "cheaper");
        assertEquals(1, preview.changes().size());
        assertEquals("Expensive attraction", proposed.getName());
        verify(stops, never()).saveAll(any());
        verify(stops, never()).save(any());

        when(stops.findById(15L)).thenReturn(Optional.of(proposed));
        when(stops.saveAll(any())).thenAnswer(inv -> inv.getArgument(0));
        var saved = service.apply(preview, 7L, 9L, preview.previewId(), List.of(15L));
        assertEquals(15L, saved.get(0).getId());
        assertEquals("Local museum", saved.get(0).getName());
        assertEquals(20.0, saved.get(0).getEstimatedCostPerPerson());
        assertEquals("Confirmed dinner", confirmed.getName());
        verify(stops, times(1)).saveAll(any());
    }

    @Test
    void votedActivitiesCannotBeIncludedOrOverwrittenAfterPreview() {
        editor();
        ItineraryStop proposed = stop(15, "Museum", "PROPOSED");
        ItineraryStop voted = stop(16, "Popular tour", "PROPOSED");
        when(trips.findById(7L)).thenReturn(Optional.of(trip()));
        when(stops.findByTripIdAndDayNumberOrderByOrderIndex(7L, 1))
                .thenReturn(List.of(proposed, voted));
        // Stop 15 has no votes when previewed, but receives one before apply.
        // Explicit stubs for both IDs avoid Mockito strict-stubbing argument mismatches.
        doReturn(0, 1).when(votes).countByItemId(15L);
        doReturn(2).when(votes).countByItemId(16L);
        aiResult(15L);
        var preview = service.preview(7L, 1, 9L, "walking");
        assertEquals(15L, preview.changes().get(0).after().stopId());

        when(stops.findById(15L)).thenReturn(Optional.of(proposed));
        assertThrows(IllegalStateException.class,
                () -> service.apply(preview, 7L, 9L, preview.previewId(), List.of(15L)));
        verify(stops, never()).saveAll(any());
    }

    @Test
    void rejectsWrongUserTamperedIdsAndChangedItinerary() {
        editor();
        ItineraryStop proposed = stop(15, "Museum", "PROPOSED");
        when(trips.findById(7L)).thenReturn(Optional.of(trip()));
        when(stops.findByTripIdAndDayNumberOrderByOrderIndex(7L, 1))
                .thenReturn(List.of(proposed));
        aiResult(15L);
        var preview = service.preview(7L, 1, 9L, "surprise");
        assertThrows(IllegalArgumentException.class,
                () -> service.apply(preview, 7L, 9L, preview.previewId(), List.of(999L)));
        assertThrows(IllegalArgumentException.class,
                () -> service.apply(preview, 7L, 9L, preview.previewId(), List.of(15L, 15L)));
        when(members.findByTripIdAndUserId(7L, 10L))
                .thenReturn(Optional.of(TripMember.builder().role("EDITOR").build()));
        assertThrows(IllegalArgumentException.class,
                () -> service.apply(preview, 7L, 10L, preview.previewId(), List.of(15L)));
        when(stops.findById(15L)).thenReturn(Optional.of(proposed));
        proposed.setName("Edited by another member");
        assertThrows(IllegalStateException.class,
                () -> service.apply(preview, 7L, 9L, preview.previewId(), List.of(15L)));
        verify(stops, never()).saveAll(any());
    }

    @Test
    void viewersCannotRequestQuickActions() {
        when(members.findByTripIdAndUserId(7L, 9L))
                .thenReturn(Optional.of(TripMember.builder().role("VIEWER").build()));
        assertThrows(IllegalStateException.class, () -> service.preview(7L, 1, 9L, "cheaper"));
        verifyNoInteractions(ai, stops);
    }
}
