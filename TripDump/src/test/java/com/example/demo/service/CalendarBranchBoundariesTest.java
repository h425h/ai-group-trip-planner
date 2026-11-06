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
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.util.List;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Focuses on date parsing, event filtering, time fallbacks and escaping in calendar export. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class CalendarBranchBoundariesTest {
    @Mock TripRepository trips;
    @Mock ItineraryStopRepository stops;
    @InjectMocks CalendarService service;

    private Trip trip;

    @BeforeEach void configure() {
        trip = Trip.builder().id(9L).title("Trip, with punctuation").rawStartDate("2026-11-10").dates("10 November 2026").build();
        when(trips.findById(9L)).thenReturn(Optional.of(trip));
    }

    private ItineraryStop stop(long id, int day, String time, Integer duration, String explicitEnd, String status) {
        return ItineraryStop.builder().id(id).dayNumber(day).time(time).duration(duration)
                .endTime(explicitEnd).status(status).name("Museum").note("Plan").build();
    }

    @Test void rejectsInvalidDayFilterAndUnknownTrip() {
        assertThrows(IllegalArgumentException.class, () -> service.generateIcs(9L, 0));
        assertThrows(IllegalArgumentException.class, () -> service.generateIcs(9L, -1));
        assertThrows(IllegalArgumentException.class, () -> service.generateIcs(100L, null));
        verify(stops, never()).findByTripIdAndDayNumberOrderByOrderIndex(anyLong(), anyInt());
    }

    @Test void dayFilterSelectsOnlyItsDay() {
        when(stops.findByTripIdAndDayNumberOrderByOrderIndex(9L, 2)).thenReturn(
                List.of(stop(1, 2, "09:00", 45, null, "CONFIRMED")));
        String ics = service.generateIcs(9L, 2);
        assertTrue(ics.contains("DTSTART:20261111T090000"));
        assertTrue(ics.contains("DTEND:20261111T094500"));
        assertTrue(ics.contains("STATUS:CONFIRMED"));
        verify(stops).findByTripIdAndDayNumberOrderByOrderIndex(9L, 2);
        verify(stops, never()).findByTripIdOrderByDayNumberAscOrderIndexAsc(anyLong());
    }

    @Test void backlogAndDiscardedStopsNeverAppear() {
        when(stops.findByTripIdOrderByDayNumberAscOrderIndexAsc(9L)).thenReturn(List.of(
                stop(1, 0, "09:00", 60, null, "CONFIRMED"),
                stop(2, 1, "09:00", 60, null, "DISCARDED"),
                stop(3, 1, "09:00", 60, null, "PROPOSED")));
        String ics = service.generateIcs(9L, null);
        assertFalse(ics.contains("stop-1@"));
        assertFalse(ics.contains("stop-2@"));
        assertTrue(ics.contains("stop-3@"));
        assertTrue(ics.contains("STATUS:TENTATIVE"));
    }

    @Test void explicitEndCrossesMidnightWhileEqualEndUsesOneHourDefault() {
        when(stops.findByTripIdOrderByDayNumberAscOrderIndexAsc(9L)).thenReturn(List.of(
                stop(1, 1, "23:30", null, "00:15", "CONFIRMED"),
                stop(2, 1, "18:00", 0, "18:00", "PROPOSED"),
                stop(3, 1, "19:00", -1, null, "PROPOSED")));
        String ics = service.generateIcs(9L, null);
        assertTrue(ics.contains("DTEND:20261111T001500"));
        assertTrue(ics.contains("DTEND:20261110T190000"));
        assertTrue(ics.contains("DTEND:20261110T200000"));
    }

    @Test void invalidTimesFallBackAndTwelveHourInputsWork() {
        when(stops.findByTripIdOrderByDayNumberAscOrderIndexAsc(9L)).thenReturn(List.of(
                stop(1, 1, "nonsense", null, "nonsense", "PROPOSED"),
                stop(2, 1, "3:45 PM", 30, null, "CONFIRMED"),
                stop(3, 1, null, null, null, "PROPOSED")));
        String ics = service.generateIcs(9L, null);
        assertTrue(ics.contains("DTSTART:20261110T154500"));
        assertTrue(ics.contains("DTEND:20261110T161500"));
        assertEquals(2, ics.split("DTSTART:20261110T090000", -1).length - 1);
    }

    @Test void legacyDateFormatsAreSupported() {
        for (String dates : List.of("10 November 2026", "November 10, 2026", "10 Nov 2026", "Nov 10 2026")) {
            trip.setRawStartDate(null);
            trip.setDates(dates);
            when(stops.findByTripIdOrderByDayNumberAscOrderIndexAsc(9L)).thenReturn(
                    List.of(stop(1, 1, "10:00", 30, null, "CONFIRMED")));
            assertTrue(service.generateIcs(9L, null).contains("DTSTART:20261110T100000"), dates);
        }
    }

    @Test void invalidAndMissingDatesAreRejected() {
        trip.setRawStartDate("2026-02-30");
        assertThrows(IllegalArgumentException.class, () -> service.generateIcs(9L, null));
        trip.setRawStartDate(null);
        for (String dates : List.of("", "sometime", "32 November 2026", "November 32, 2026")) {
            trip.setDates(dates);
            assertThrows(IllegalArgumentException.class, () -> service.generateIcs(9L, null), dates);
        }
        trip.setDates(null);
        assertThrows(IllegalArgumentException.class, () -> service.generateIcs(9L, null));
    }

    @Test void nullAndPresentMetadataAreHandledWithoutMalformedIcs() {
        ItineraryStop blank = stop(1, 1, "10:00", 60, null, "PROPOSED");
        blank.setName(null); blank.setNote(null); blank.setCategory(null); blank.setLocation(null);
        ItineraryStop details = stop(2, 1, "11:00", 30, null, "CONFIRMED");
        details.setName("A,B;C\\D"); details.setNote("First\r\nSecond");
        details.setCategory("FOOD"); details.setLocation("  ");
        ItineraryStop realLocation = stop(3, 1, "12:00", 15, null, "CONFIRMED");
        realLocation.setLocation("Sydney, Australia");
        when(stops.findByTripIdOrderByDayNumberAscOrderIndexAsc(9L)).thenReturn(List.of(blank, details, realLocation));
        String ics = service.generateIcs(9L, null);
        assertTrue(ics.contains("SUMMARY:A\\,B\\;C\\\\D"));
        assertTrue(ics.contains("DESCRIPTION:First\\nSecond"));
        assertTrue(ics.contains("LOCATION:Sydney\\, Australia"));
        assertTrue(ics.contains("CATEGORIES:FOOD"));
    }

    @Test void longMultibyteTextIsFoldedWithoutBreakingEvents() {
        ItineraryStop longName = stop(1, 1, "10:00", 30, null, "CONFIRMED");
        longName.setName("Sydney café ".repeat(30));
        when(stops.findByTripIdOrderByDayNumberAscOrderIndexAsc(9L)).thenReturn(List.of(longName));
        String ics = service.generateIcs(9L, null);
        assertTrue(ics.contains("\r\n "));
        assertTrue(ics.contains("END:VEVENT"));
        for (String line : ics.split("\r\n")) {
            assertTrue(line.getBytes(java.nio.charset.StandardCharsets.UTF_8).length <= 75, line);
        }
    }
}
