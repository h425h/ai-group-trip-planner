package com.example.demo.service;

import com.example.demo.model.*;
import com.example.demo.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Exercise remaining starter-pack input validation and itinerary placement decisions. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class StarterPackUncoveredBranchesTest {
    @Mock DestinationService destinations;
    @Mock TripRepository trips;
    @Mock TripMemberRepository members;
    @Mock TripLegRepository legs;
    @Mock ItineraryStopRepository stops;
    @InjectMocks TripExperienceService service;

    Trip trip;
    DestinationService.City city;
    User user;

    private DestinationService.Attraction place(String id, Integer duration, String category) {
        return new DestinationService.Attraction(id, id + " place", List.of(), category,
                duration, -33.8, 151.2, "An interesting place", null);
    }

    private DestinationService.City catalog(DestinationService.Attraction... places) {
        return new DestinationService.City("sydney", "Sydney", "AU", "Australia", List.of(),
                "Oceania", -33.8, 151.2, "Sydney", null, Arrays.asList(places));
    }

    @BeforeEach void setup() {
        trip = Trip.builder().id(7L).city("Sydney").country("Australia")
                .rawStartDate("2026-10-24").rawEndDate("2026-10-26").build();
        user = User.builder().id(2L).build();
        city = catalog(place("opera", 90, "ACTIVITY"));
        when(members.findByTripIdAndUserId(7L, 2L))
                .thenReturn(Optional.of(TripMember.builder().trip(trip).user(user).role("EDITOR").build()));
        when(trips.findByIdForUpdate(7L)).thenReturn(Optional.of(trip));
        when(destinations.findCityById("sydney")).thenReturn(Optional.of(city));
        when(destinations.findCity("Sydney", "Australia")).thenReturn(Optional.of(city));
        when(legs.findByTripIdOrderByOrderIndexAsc(7L)).thenReturn(List.of());
        when(stops.findByTripIdOrderByDayNumberAscOrderIndexAsc(7L)).thenReturn(List.of());
        when(stops.saveAll(any())).thenAnswer(i -> i.getArgument(0));
    }

    private TripExperienceService.StarterPackRequest request(List<String> places, Integer day, String time) {
        return new TripExperienceService.StarterPackRequest("sydney", places, day, time);
    }

    private void bad(TripExperienceService.StarterPackRequest request) {
        ResponseStatusException failure = assertThrows(ResponseStatusException.class,
                () -> service.addStarterPack(7L, 2L, request));
        assertEquals(HttpStatus.BAD_REQUEST, failure.getStatusCode());
    }

    @Test void rejectsMissingOversizedAndMalformedPlaceCollectionsBeforeAnyWrite() {
        bad(null);
        bad(request(null, 1, "09:00"));
        bad(request(List.of(), 1, "09:00"));
        bad(request(IntStream.range(0, 13).mapToObj(i -> "place-" + i).toList(), 1, "09:00"));
        bad(request(Arrays.asList((String)null, "opera"), 1, "09:00"));
        bad(request(List.of("  ", "opera"), 1, "09:00"));
        bad(request(List.of("opera", "opera"), 1, "09:00"));
        verify(stops, never()).saveAll(any());
    }

    @Test void missingCityAndNullDayOrTimeAreRejected() {
        bad(new TripExperienceService.StarterPackRequest("unknown", List.of("opera"), 1, "09:00"));
        bad(request(List.of("opera"), null, "09:00"));
        bad(request(List.of("opera"), 1, null));
        verify(stops, never()).saveAll(any());
    }

    @Test void invalidTripDateSpansAndMissingEndDateAreRejected() {
        trip.setRawEndDate(null);
        bad(request(List.of("opera"), 1, "09:00"));
        trip.setRawEndDate("2027-12-01");
        bad(request(List.of("opera"), 1, "09:00"));
        trip.setRawEndDate("2026-10-25");
        bad(request(List.of("opera"), 3, "09:00"));
        verify(stops, never()).saveAll(any());
    }

    @Test void rejectsAbsentZeroAndExcessiveCatalogDurations() {
        city = catalog(place("none", null, "ACTIVITY"), place("zero", 0, "ACTIVITY"),
                place("long", 721, "ACTIVITY"));
        when(destinations.findCityById("sydney")).thenReturn(Optional.of(city));
        when(destinations.findCity("Sydney", "Australia")).thenReturn(Optional.of(city));
        for (String id : List.of("none", "zero", "long")) bad(request(List.of(id), 1, "09:00"));
        verify(stops, never()).saveAll(any());
    }

    @Test void allowedTripLegCanProvideDestinationWithoutMatchingPrimaryCity() {
        when(destinations.findCity("Sydney", "Australia")).thenReturn(Optional.empty());
        when(legs.findByTripIdOrderByOrderIndexAsc(7L))
                .thenReturn(List.of(TripLeg.builder().city("Sydney").startDay(1).endDay(2).build()));
        when(destinations.matchesCity(city, "Sydney")).thenReturn(true);
        var result = service.addStarterPack(7L, 2L, request(List.of("opera"), 1, "09:00"));
        assertEquals(1, result.added());
    }

    @Test void otherCityLegOutsideSelectedDayDoesNotBlockPrimaryCity() {
        when(legs.findByTripIdOrderByOrderIndexAsc(7L))
                .thenReturn(List.of(TripLeg.builder().city("Melbourne").startDay(2).endDay(3).build()));
        when(destinations.matchesCity(city, "Melbourne")).thenReturn(false);
        var result = service.addStarterPack(7L, 2L, request(List.of("opera"), 1, "09:00"));
        assertEquals(1, result.added());
    }

    @Test void invalidAttractionCategoryFallsBackAndMissingPhotoIsAllowed() {
        city = catalog(place("gallery", 60, "UNLISTED"));
        when(destinations.findCityById("sydney")).thenReturn(Optional.of(city));
        when(destinations.findCity("Sydney", "Australia")).thenReturn(Optional.of(city));
        var result = service.addStarterPack(7L, 2L, request(List.of("gallery"), 1, "08:15"));
        assertEquals("ACTIVITY", result.stops().getFirst().getCategory());
        assertNull(result.stops().getFirst().getImageUrl());
        assertEquals("08:15", result.stops().getFirst().getTime());
    }

    @Test void discardedPreviouslySelectedAttractionCanBeAddedAgain() {
        var discarded = ItineraryStop.builder().dayNumber(1).name("opera place")
                .status("DISCARDED").destinationAttractionId("sydney:opera").build();
        when(stops.findByTripIdOrderByDayNumberAscOrderIndexAsc(7L)).thenReturn(List.of(discarded));
        var result = service.addStarterPack(7L, 2L, request(List.of("opera"), 1, "10:00"));
        assertEquals(1, result.added());
        assertEquals(0, result.skipped());
    }
}
