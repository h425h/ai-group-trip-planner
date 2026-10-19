package com.example.demo.service;

import com.example.demo.model.ItineraryStop;
import com.example.demo.repository.ItineraryStopRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CalendarStopEditingTest {
    @Mock ItineraryStopRepository stops;
    @InjectMocks TripService trips;

    @Test
    void calendarEditCanMoveAnEventAndRemoveAnOptionalCost() {
        ItineraryStop stop = ItineraryStop.builder().id(1L).name("Museum").dayNumber(1)
                .time("10:00").duration(60).estimatedCostPerPerson(20.0).build();
        when(stops.findById(1L)).thenReturn(Optional.of(stop));
        when(stops.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        ItineraryStop result = trips.updateStop(1L, "23:30", "Evening museum", "Bring tickets", "ACTIVITY", 3, 120, null, true);
        assertEquals(3, result.getDayNumber());
        assertEquals("23:30", result.getTime());
        assertEquals("01:30", result.getEndTime());
        assertNull(result.getEstimatedCostPerPerson());
        assertEquals("Bring tickets", result.getNote());
    }

    @Test
    void ordinaryPartialUpdateKeepsAnOmittedCost() {
        ItineraryStop stop = ItineraryStop.builder().id(1L).estimatedCostPerPerson(20.0).build();
        when(stops.findById(1L)).thenReturn(Optional.of(stop));
        when(stops.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        assertEquals(20.0, trips.updateStop(1L, null, "New name", null, null, null, null, null, false).getEstimatedCostPerPerson());
    }
}
