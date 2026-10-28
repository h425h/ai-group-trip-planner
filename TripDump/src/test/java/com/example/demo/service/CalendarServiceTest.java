package com.example.demo.service;

import com.example.demo.model.ItineraryStop;
import com.example.demo.model.Trip;
import com.example.demo.repository.ItineraryStopRepository;
import com.example.demo.repository.TripRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CalendarServiceTest {

    @Mock private TripRepository tripRepository;
    @Mock private ItineraryStopRepository itineraryStopRepository;

    @InjectMocks private CalendarService calendarService;

    private Trip trip;

    @BeforeEach
    void setUp() {
        trip = Trip.builder()
                .id(1L).city("Tokyo").title("Tokyo Trip")
                .rawStartDate("2026-12-01").rawEndDate("2026-12-05")
                .dates("December 1-5, 2026")
                .build();
    }

    @Test
    void generateIcs_shouldProduceValidCalendar() {
        ItineraryStop stop = ItineraryStop.builder()
                .id(1L).trip(trip).dayNumber(1).name("Temple Visit")
                .time("09:00").duration(120).status("CONFIRMED")
                .orderIndex(0)
                .build();
        when(tripRepository.findById(1L)).thenReturn(Optional.of(trip));
        when(itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(1L)).thenReturn(List.of(stop));

        String ics = calendarService.generateIcs(1L, null);

        assertTrue(ics.contains("BEGIN:VCALENDAR"));
        assertTrue(ics.contains("END:VCALENDAR"));
        assertTrue(ics.contains("BEGIN:VEVENT"));
        assertTrue(ics.contains("SUMMARY:Temple Visit"));
        assertTrue(ics.contains("STATUS:CONFIRMED"));
    }

    @Test
    void generateIcs_shouldFilterByDay() {
        ItineraryStop stop = ItineraryStop.builder()
                .id(1L).trip(trip).dayNumber(2).name("Day 2 activity")
                .time("10:00").duration(60).status("PROPOSED")
                .orderIndex(0)
                .build();
        when(tripRepository.findById(1L)).thenReturn(Optional.of(trip));
        when(itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(1L, 2)).thenReturn(List.of(stop));

        String ics = calendarService.generateIcs(1L, 2);

        assertTrue(ics.contains("Day 2 activity"));
        assertTrue(ics.contains("STATUS:TENTATIVE"));
    }

    @Test
    void generateIcs_shouldHandleEmptyItinerary() {
        when(tripRepository.findById(1L)).thenReturn(Optional.of(trip));
        when(itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(1L)).thenReturn(List.of());

        String ics = calendarService.generateIcs(1L, null);

        assertTrue(ics.contains("BEGIN:VCALENDAR"));
        assertTrue(ics.contains("END:VCALENDAR"));
        assertFalse(ics.contains("BEGIN:VEVENT"));
    }

    @Test
    void generateIcs_shouldUseDefaultStartDate_whenRawStartDateNull() {
        trip.setRawStartDate(null);
        ItineraryStop stop = ItineraryStop.builder()
                .id(1L).trip(trip).dayNumber(1).name("Flexible Activity")
                .time("14:00").duration(90).status("PROPOSED")
                .orderIndex(0)
                .build();
        when(tripRepository.findById(1L)).thenReturn(Optional.of(trip));
        when(itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(1L)).thenReturn(List.of(stop));

        String ics = calendarService.generateIcs(1L, null);

        assertTrue(ics.contains("Flexible Activity"));
    }

    @Test
    void generateIcs_shouldHandleNullTime() {
        ItineraryStop stop = ItineraryStop.builder()
                .id(1L).trip(trip).dayNumber(1).name("No time set")
                .duration(60).status("PROPOSED")
                .orderIndex(0)
                .build();
        when(tripRepository.findById(1L)).thenReturn(Optional.of(trip));
        when(itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(1L)).thenReturn(List.of(stop));

        String ics = calendarService.generateIcs(1L, null);

        assertTrue(ics.contains("No time set"));
    }

    @Test
    void generateIcs_shouldThrow_whenTripNotFound() {
        when(tripRepository.findById(999L)).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class, () -> calendarService.generateIcs(999L, null));
    }
}
