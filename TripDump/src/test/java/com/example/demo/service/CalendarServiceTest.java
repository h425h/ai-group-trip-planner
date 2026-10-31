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

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class CalendarServiceTest {
    @Mock TripRepository trips;
    @Mock ItineraryStopRepository stops;
    @InjectMocks CalendarService calendar;
    Trip trip;

    @BeforeEach
    void setup() {
        trip = Trip.builder().id(7L).title("Sydney adventure").rawStartDate("2026-10-03").build();
    }

    private String export(ItineraryStop... events) {
        when(trips.findById(7L)).thenReturn(Optional.of(trip));
        when(stops.findByTripIdOrderByDayNumberAscOrderIndexAsc(7L)).thenReturn(List.of(events));
        return calendar.generateIcs(7L, null);
    }

    @Test
    void exportsStableIdentifiersAndCorrectOvernightDates() {
        String result = export(ItineraryStop.builder().id(11L).dayNumber(2).time("23:30")
                .duration(120).name("Night ferry").status("CONFIRMED").build());
        assertTrue(result.contains("UID:trip-7-stop-11@tripdump.local\r\n"));
        assertTrue(result.matches("(?s).*DTSTAMP:\\d{8}T\\d{6}Z\\r\\n.*"));
        assertTrue(result.contains("DTSTART:20261004T233000\r\n"));
        assertTrue(result.contains("DTEND:20261005T013000\r\n"));
        assertTrue(result.contains("STATUS:CONFIRMED\r\n"));
    }

    @Test
    void doesNotExportBacklogOrDiscardedProposals() {
        String result = export(ItineraryStop.builder().id(1L).dayNumber(0).name("Unscheduled").build(),
                ItineraryStop.builder().id(2L).dayNumber(1).status("DISCARDED").name("Discarded").build(),
                ItineraryStop.builder().id(3L).dayNumber(1).name("Actual plan").build());
        assertFalse(result.contains("Unscheduled"));
        assertFalse(result.contains("Discarded"));
        assertTrue(result.contains("SUMMARY:Actual plan"));
        assertEquals(1, result.split("BEGIN:VEVENT", -1).length - 1);
    }

    @Test
    void preservesUnicodeWhileEscapingAndFoldingContent() {
        String name = "悉尼海港🌊".repeat(25);
        String result = export(ItineraryStop.builder().id(1L).dayNumber(1).name(name)
                .note("First, second; third\\fourth\r\nLast\rLine").build());
        for (String line : result.split("\r\n")) assertTrue(line.getBytes(StandardCharsets.UTF_8).length <= 75);
        String unfolded = result.replace("\r\n ", "");
        assertTrue(unfolded.contains("SUMMARY:" + name));
        assertTrue(unfolded.contains("DESCRIPTION:First\\, second\\; third\\\\fourth\\nLast\\nLine"));
        assertFalse(result.contains("\uFFFD"));
    }

    @Test
    void honoursTheYearInLegacyDatesAndHandlesInvalidTimes() {
        trip.setRawStartDate(null);
        trip.setDates("6-11 July 2027");
        String result = export(ItineraryStop.builder().id(1L).dayNumber(1).name("Breakfast")
                .time("99:80").duration(-5).build());
        assertTrue(result.contains("DTSTART:20270706T090000"));
        assertTrue(result.contains("DTEND:20270706T100000"));
    }

    @Test
    void usesExplicitEndTimeWhenDurationIsMissing() {
        String result = export(ItineraryStop.builder().id(1L).dayNumber(1).name("Train")
                .time("11:30 PM").endTime("1:15 AM").build());
        assertTrue(result.contains("DTSTART:20261003T233000"));
        assertTrue(result.contains("DTEND:20261004T011500"));
    }

    @Test
    void requiresRealDatesRatherThanInventingAnExportDate() {
        trip.setRawStartDate(null);
        trip.setDates("Dates TBD");
        assertThrows(IllegalArgumentException.class, () -> export());
    }

    @Test
    void rejectsImpossibleLegacyDates() {
        trip.setRawStartDate(null);
        trip.setDates("31 February 2026");
        assertThrows(IllegalArgumentException.class, () -> export());
    }

    @Test
    void exportsOnlyTheRequestedScheduledDay() {
        when(trips.findById(7L)).thenReturn(Optional.of(trip));
        when(stops.findByTripIdAndDayNumberOrderByOrderIndex(7L, 3)).thenReturn(List.of(
                ItineraryStop.builder().id(9L).dayNumber(3).name("Museum").time("10:00").build()));
        assertTrue(calendar.generateIcs(7L, 3).contains("DTSTART:20261005T100000"));
        verify(stops, never()).findByTripIdOrderByDayNumberAscOrderIndexAsc(anyLong());
        assertThrows(IllegalArgumentException.class, () -> calendar.generateIcs(7L, 0));
    }
}
