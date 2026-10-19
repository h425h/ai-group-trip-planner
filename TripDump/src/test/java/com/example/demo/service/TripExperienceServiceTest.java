package com.example.demo.service;

import com.example.demo.model.*;
import com.example.demo.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TripExperienceServiceTest {
    @Mock DestinationService destinations;
    @Mock TripRepository trips;
    @Mock TripMemberRepository members;
    @Mock TripLegRepository legs;
    @Mock ItineraryStopRepository stops;
    @InjectMocks TripExperienceService service;

    private Trip trip;
    private User user;
    private DestinationService.City city;

    @BeforeEach void fixture() {
        trip = Trip.builder().id(7L).city("Sydney").country("Australia").rawStartDate("2026-10-24").rawEndDate("2026-10-26").build();
        user = User.builder().id(2L).build();
        var photo = new DestinationService.Photo("/images/destinations/opera.webp", "https://commons.wikimedia.org/wiki/File:Opera.jpg", "Photographer", "CC BY-SA 4.0", "Opera House");
        var opera = new DestinationService.Attraction("opera", "Sydney Opera House", List.of(), "ACTIVITY", 90, -33.85, 151.21, "A harbourside landmark.", photo);
        var bridge = new DestinationService.Attraction("bridge", "Harbour Bridge", List.of(), "ACTIVITY", 60, -33.85, 151.21, "Walk across the harbour.", photo);
        city = new DestinationService.City("sydney", "Sydney", "AU", "Australia", List.of("悉尼"), "Oceania", -33.86, 151.20, "Harbour city", photo, List.of(opera, bridge));
    }

    private void authorized() {
        when(members.findByTripIdAndUserId(7L, 2L)).thenReturn(Optional.of(TripMember.builder().trip(trip).user(user).role("EDITOR").build()));
        when(trips.findByIdForUpdate(7L)).thenReturn(Optional.of(trip));
    }

    private void validCity() {
        when(destinations.findCityById("sydney")).thenReturn(Optional.of(city));
    }

    private void validTrip() {
        authorized(); validCity();
        when(destinations.findCity("Sydney", "Australia")).thenReturn(Optional.of(city));
        when(legs.findByTripIdOrderByOrderIndexAsc(7L)).thenReturn(List.of());
    }

    private TripExperienceService.StarterPackRequest request(List<String> ids, int day, String time) {
        return new TripExperienceService.StarterPackRequest("sydney", ids, day, time);
    }

    @Test void anonymousRequestCannotReadOrWriteTrip() {
        assertEquals(HttpStatus.UNAUTHORIZED, assertThrows(ResponseStatusException.class, () -> service.addStarterPack(7L, null, request(List.of("opera"), 1, "09:00"))).getStatusCode());
        verifyNoInteractions(trips, stops, destinations);
    }

    @Test void outsidersAndViewersCannotAddEvenWhenCallingServiceDirectly() {
        when(members.findByTripIdAndUserId(7L, 2L)).thenReturn(Optional.empty());
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class, () -> service.addStarterPack(7L, 2L, request(List.of("opera"), 1, "09:00"))).getStatusCode());
        when(members.findByTripIdAndUserId(7L, 2L)).thenReturn(Optional.of(TripMember.builder().role("VIEWER").build()));
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(ResponseStatusException.class, () -> service.addStarterPack(7L, 2L, request(List.of("opera"), 1, "09:00"))).getStatusCode());
        verifyNoInteractions(trips, stops, destinations);
    }

    @Test void chosenPlacesPersistTogetherWithPhotosCoordinatesAndProposedStatus() {
        validTrip();
        when(stops.findByTripIdOrderByDayNumberAscOrderIndexAsc(7L)).thenReturn(List.of(ItineraryStop.builder().dayNumber(2).orderIndex(3).name("Lunch").build()));
        when(stops.saveAll(any())).thenAnswer(call -> call.getArgument(0));
        var result = service.addStarterPack(7L, 2L, request(List.of("opera", "bridge"), 2, "09:00"));
        assertEquals(2, result.added()); assertEquals(0, result.skipped());
        var first = result.stops().getFirst(); var second = result.stops().getLast();
        assertEquals("09:00", first.getTime()); assertEquals("10:30", first.getEndTime()); assertEquals("11:00", second.getTime());
        assertEquals(4, first.getOrderIndex()); assertEquals(5, second.getOrderIndex());
        assertEquals("MANUAL", first.getSource()); assertEquals("PROPOSED", first.getStatus()); assertEquals(user, first.getCreatedBy());
        assertEquals("sydney:opera", first.getDestinationAttractionId()); assertEquals(city.attractions().getFirst().photo().url(), first.getImageUrl());
        assertEquals(-33.85, first.getLatitude()); assertNull(first.getEstimatedCostPerPerson());
        verify(stops, times(1)).saveAll(any());
    }

    @Test void repeatedSelectionsAreSkippedAndDoNotCreateDuplicateOrConsumeTime() {
        validTrip();
        when(stops.findByTripIdOrderByDayNumberAscOrderIndexAsc(7L)).thenReturn(List.of(ItineraryStop.builder().name("Sydney Opera House").destinationAttractionId("sydney:opera").build()));
        when(stops.saveAll(any())).thenAnswer(call -> call.getArgument(0));
        var result = service.addStarterPack(7L, 2L, request(List.of("opera", "bridge"), 1, "09:00"));
        assertEquals(1, result.added()); assertEquals(1, result.skipped()); assertEquals("09:00", result.stops().getFirst().getTime());
    }

    @Test void entirelyRepeatedRequestDoesNotWrite() {
        validTrip();
        when(stops.findByTripIdOrderByDayNumberAscOrderIndexAsc(7L)).thenReturn(List.of(ItineraryStop.builder().name("Sydney Opera House").build()));
        assertEquals(0, service.addStarterPack(7L, 2L, request(List.of("opera"), 1, "09:00")).added());
        verify(stops, never()).saveAll(any());
    }

    @Test void unknownAttractionCannotPartiallySaveEarlierValidSelection() {
        validTrip();
        assertEquals(HttpStatus.BAD_REQUEST, assertThrows(ResponseStatusException.class, () -> service.addStarterPack(7L, 2L, request(List.of("opera", "paris-tower"), 1, "09:00"))).getStatusCode());
        verifyNoInteractions(stops);
    }

    @Test void overflowCannotPartiallySaveEarlierValidSelection() {
        validTrip();
        when(stops.findByTripIdOrderByDayNumberAscOrderIndexAsc(7L)).thenReturn(List.of());
        assertThrows(ResponseStatusException.class, () -> service.addStarterPack(7L, 2L, request(List.of("opera", "bridge"), 1, "22:00")));
        verify(stops, never()).saveAll(any());
    }

    @Test void invalidAndOutOfRangeDaysAreRejected() {
        authorized(); validCity();
        for (int day : List.of(0, -1, 4, 100000)) assertThrows(ResponseStatusException.class, () -> service.addStarterPack(7L, 2L, request(List.of("opera"), day, "09:00")));
        verifyNoInteractions(stops, legs);
    }

    @Test void missingExactDatesAndReversedDatesAreRejected() {
        authorized(); validCity();
        trip.setRawStartDate(null);
        assertThrows(ResponseStatusException.class, () -> service.addStarterPack(7L, 2L, request(List.of("opera"), 1, "09:00")));
        trip.setRawStartDate("2026-10-27");
        assertThrows(ResponseStatusException.class, () -> service.addStarterPack(7L, 2L, request(List.of("opera"), 1, "09:00")));
        verifyNoInteractions(stops);
    }

    @Test void arbitraryCityDoesNotBelongToTrip() {
        authorized(); validCity();
        when(destinations.findCity("Sydney", "Australia")).thenReturn(Optional.empty());
        when(legs.findByTripIdOrderByOrderIndexAsc(7L)).thenReturn(List.of());
        assertThrows(ResponseStatusException.class, () -> service.addStarterPack(7L, 2L, request(List.of("opera"), 1, "09:00")));
        verifyNoInteractions(stops);
    }

    @Test void primaryCityIsRejectedDuringAnotherCityLeg() {
        authorized(); validCity();
        when(destinations.findCity("Sydney", "Australia")).thenReturn(Optional.of(city));
        when(legs.findByTripIdOrderByOrderIndexAsc(7L)).thenReturn(List.of(TripLeg.builder().city("Melbourne").startDay(2).endDay(3).build()));
        when(destinations.matchesCity(city, "Melbourne")).thenReturn(false);
        assertThrows(ResponseStatusException.class, () -> service.addStarterPack(7L, 2L, request(List.of("opera"), 2, "09:00")));
        verifyNoInteractions(stops);
    }

    @Test void duplicateIdsAndEmptySelectionsAreRejected() {
        authorized();
        assertThrows(ResponseStatusException.class, () -> service.addStarterPack(7L, 2L, request(List.of("opera", "opera"), 1, "09:00")));
        assertThrows(ResponseStatusException.class, () -> service.addStarterPack(7L, 2L, request(List.of(), 1, "09:00")));
        verifyNoInteractions(stops, destinations);
    }

    @Test void invalidStartTimesAreRejected() {
        validTrip();
        for (String time : List.of("24:00", "25:10", "09:70", "9am", "", "9:00")) assertThrows(ResponseStatusException.class, () -> service.addStarterPack(7L, 2L, request(List.of("opera"), 1, time)));
        verifyNoInteractions(stops);
    }
}
