package com.example.demo.controller;

import com.example.demo.model.TripMember;
import com.example.demo.repository.TripMemberRepository;
import com.example.demo.service.TripService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpSession;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TripHistoryAccessTest {
    @Mock TripMemberRepository tripMemberRepository;
    @Mock TripService tripService;
    @InjectMocks TripController controller;
    MockHttpSession session;

    @BeforeEach
    void setup() {
        session = new MockHttpSession();
        session.setAttribute("userId", 1L);
    }

    @Test
    void outsiderCannotClearHistoryUsingBodyTripId() {
        assertEquals(403, controller.clearInspirationHistory(Map.of("tripId", "9"), session).getStatusCode().value());
        verifyNoInteractions(tripService);
    }

    @Test
    void viewerCannotClearHistory() {
        when(tripMemberRepository.findByTripIdAndUserId(9L, 1L)).thenReturn(Optional.of(TripMember.builder().role("VIEWER").build()));
        assertEquals(403, controller.clearInspirationHistory(Map.of("tripId", "9"), session).getStatusCode().value());
        verifyNoInteractions(tripService);
    }

    @Test
    void editorCanClearTheirOwnTripsHistory() {
        when(tripMemberRepository.findByTripIdAndUserId(9L, 1L)).thenReturn(Optional.of(TripMember.builder().role("EDITOR").build()));
        assertEquals(200, controller.clearInspirationHistory(Map.of("tripId", "9"), session).getStatusCode().value());
        verify(tripService).clearInspirationHistory(9L);
    }

    @Test
    void malformedTripIdReturnsBadRequest() {
        assertEquals(400, controller.clearInspirationHistory(Map.of("tripId", "invalid"), session).getStatusCode().value());
        verifyNoInteractions(tripService);
    }
}
