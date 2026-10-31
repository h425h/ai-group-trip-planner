package com.example.demo.service;

import com.example.demo.model.ItineraryStop;
import com.example.demo.model.Trip;
import com.example.demo.model.TripMember;
import com.example.demo.repository.ItineraryStopRepository;
import com.example.demo.repository.TripMemberRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TripChangePermissionsTest {
    @Mock ItineraryStopRepository stops;
    @Mock TripMemberRepository memberships;
    @InjectMocks TripService service;

    private ItineraryStop stop(long id, int order) {
        return ItineraryStop.builder().id(id).trip(Trip.builder().id(7L).build())
                .dayNumber(1).orderIndex(order).status("PROPOSED").build();
    }

    @Test
    void onlyOwnersCanConfirm() {
        var activity = stop(10, 0);
        when(stops.findById(10L)).thenReturn(Optional.of(activity));
        when(memberships.findByTripIdAndUserId(7L, 1L))
                .thenReturn(Optional.of(TripMember.builder().role("EDITOR").build()));
        assertThrows(IllegalStateException.class, () -> service.setItemStatus(10L, "CONFIRMED", 1L));
        verify(stops, never()).save(any());

        when(memberships.findByTripIdAndUserId(7L, 2L))
                .thenReturn(Optional.of(TripMember.builder().role("OWNER").build()));
        when(stops.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        assertEquals("CONFIRMED", service.setItemStatus(10L, "CONFIRMED", 2L).getStatus());
        assertThrows(IllegalArgumentException.class, () -> service.setItemStatus(10L, "INVALID", 2L));
    }

    @Test
    void orderChangesPersistAndViewersCannotReorder() {
        var first = stop(10, 0);
        var second = stop(11, 1);
        var third = stop(12, 2);
        when(memberships.findByTripIdAndUserId(7L, 1L))
                .thenReturn(Optional.of(TripMember.builder().role("EDITOR").build()));
        when(stops.findById(11L)).thenReturn(Optional.of(second));
        when(stops.findByTripIdAndDayNumberOrderByOrderIndex(7L, 1))
                .thenReturn(List.of(first, second, third));
        when(stops.saveAll(any())).thenAnswer(invocation -> invocation.getArgument(0));
        var moved = service.moveStop(7L, 11L, "up", 1L);
        assertEquals(List.of(11L, 10L, 12L), moved.stream().map(ItineraryStop::getId).toList());
        assertEquals(List.of(0, 1, 2), moved.stream().map(ItineraryStop::getOrderIndex).toList());

        when(memberships.findByTripIdAndUserId(7L, 2L))
                .thenReturn(Optional.of(TripMember.builder().role("VIEWER").build()));
        assertThrows(IllegalStateException.class, () -> service.moveStop(7L, 11L, "down", 2L));
        verify(stops).saveAll(any());
    }
}
