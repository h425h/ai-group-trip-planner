package com.example.demo.service;

import com.example.demo.dto.CreateTripRequest;
import com.example.demo.model.Trip;
import com.example.demo.model.TripMember;
import com.example.demo.model.User;
import com.example.demo.repository.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Regression coverage for destination identity, attributed covers and trip input boundaries. */
@ExtendWith(MockitoExtension.class)
class TripDestinationTest {
    private static final DestinationService REAL_CATALOG = new DestinationService();
    private static final DestinationService.City SYDNEY = REAL_CATALOG.findCityById("sydney").orElseThrow();
    private static final DestinationService.City KYOTO = REAL_CATALOG.findCityById("kyoto").orElseThrow();

    @Mock DestinationService destinationService;
    @Mock TripRepository tripRepository;
    @Mock TripMemberRepository tripMemberRepository;
    @Mock UserRepository userRepository;
    @Mock TripLegRepository tripLegRepository;
    @Mock ItineraryStopRepository itineraryStopRepository;
    @InjectMocks TripService service;

    private CreateTripRequest request(String destination, String country) {
        var request = new CreateTripRequest();
        request.setDestination(destination);
        request.setCountry(country);
        request.setStartDate("2026-11-10");
        request.setEndDate("2026-11-12");
        request.setPeople(2);
        return request;
    }

    private void canCreate() {
        when(tripRepository.save(any())).thenAnswer(call -> call.getArgument(0));
        when(userRepository.findById(2L)).thenReturn(Optional.of(User.builder().id(2L).build()));
    }

    private Trip existingTrip() {
        return Trip.builder().id(7L).city("Sydney").country("Australia").title("Our harbour weekend")
                .imageUrl(SYDNEY.photo().url()).coverSourceUrl(SYDNEY.photo().sourceUrl())
                .coverCredit(SYDNEY.photo().credit()).coverLicense(SYDNEY.photo().license()).build();
    }

    private void canEdit(Trip trip) {
        when(tripRepository.findById(7L)).thenReturn(Optional.of(trip));
        when(tripRepository.save(any())).thenAnswer(call -> call.getArgument(0));
    }

    private Trip edit(String city, String country, String imageUrl) {
        return service.editTrip(7L, city, null, null, null, null, imageUrl, null, null, country, null);
    }

    private void mockCatalog() {
        when(destinationService.catalog()).thenReturn(new DestinationService.Catalog(
                List.of(new DestinationService.Country("AU", "Australia", List.of("澳大利亚", "澳洲")),
                        new DestinationService.Country("JP", "Japan", List.of("日本"))),
                List.of(SYDNEY, KYOTO)));
    }

    private void assertPhoto(Trip trip, DestinationService.Photo expected) {
        assertEquals(expected.url(), trip.getImageUrl());
        assertEquals(expected.sourceUrl(), trip.getCoverSourceUrl());
        assertEquals(expected.credit(), trip.getCoverCredit());
        assertEquals(expected.license(), trip.getCoverLicense());
        assertTrue(trip.getImageUrl().startsWith("https://"));
        assertFalse(trip.getCoverCredit().isBlank());
        assertFalse(trip.getCoverLicense().isBlank());
    }

    private void assertNeutral(Trip trip) {
        assertEquals("/images/custom-destination.svg", trip.getImageUrl());
        assertNull(trip.getCoverSourceUrl());
        assertNull(trip.getCoverCredit());
        assertNull(trip.getCoverLicense());
    }

    @Test void catalogIdControlsCanonicalDestinationAndRealAttributedCover() {
        canCreate();
        var request = request("悉尼", "Wrong stale field");
        request.setDestinationId("sydney");
        when(destinationService.findCityById("sydney")).thenReturn(Optional.of(SYDNEY));

        Trip trip = service.createTrip(request, 2L);

        assertEquals("Sydney", trip.getCity());
        assertEquals("Australia", trip.getCountry());
        assertEquals("Sydney, your way.", trip.getTitle());
        assertPhoto(trip, SYDNEY.photo());
        var owner = ArgumentCaptor.forClass(TripMember.class);
        verify(tripMemberRepository).save(owner.capture());
        assertSame(trip, owner.getValue().getTrip());
        assertEquals("OWNER", owner.getValue().getRole());
        assertEquals(2L, owner.getValue().getUser().getId());
        verify(destinationService, never()).findCity(any(), any());
    }

    @Test void typedChineseAliasesAreCanonicalizedOnCreation() {
        canCreate();
        when(destinationService.findCity("悉尼", "澳洲")).thenReturn(Optional.of(SYDNEY));

        Trip trip = service.createTrip(request("  悉尼  ", "澳洲"), 2L);

        assertEquals("Sydney", trip.getCity());
        assertEquals("Australia", trip.getCountry());
        assertPhoto(trip, SYDNEY.photo());
    }

    @Test void customDestinationKeepsItsNameAndGetsAnHonestNeutralCover() {
        canCreate();
        when(destinationService.findCity("My little village", "Wonderland")).thenReturn(Optional.empty());

        Trip trip = service.createTrip(request("  My little village  ", "Wonderland"), 2L);

        assertEquals("My little village", trip.getCity());
        assertEquals("Wonderland", trip.getCountry());
        assertNeutral(trip);
    }

    @Test void unknownCatalogIdIsRejectedBeforeAnyPersistence() {
        var request = request("Sydney", "Australia");
        request.setDestinationId("made-up-id");
        when(destinationService.findCityById("made-up-id")).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class, () -> service.createTrip(request, 2L));

        verifyNoInteractions(tripRepository, tripMemberRepository, userRepository, tripLegRepository);
    }

    static Stream<Arguments> invalidDateRanges() {
        return Stream.of(
                Arguments.of(null, "2026-11-12"),
                Arguments.of("2026-11-10", null),
                Arguments.of("", "2026-11-12"),
                Arguments.of("2026-02-30", "2026-03-02"),
                Arguments.of("2026-11-12", "2026-11-10"),
                Arguments.of("2026-11-10", "2027-11-11"),
                Arguments.of("tomorrow", "next Friday"));
    }

    @ParameterizedTest @MethodSource("invalidDateRanges")
    void creationRejectsInvalidDateRangesBeforeReadingCatalogOrWriting(String start, String end) {
        var request = request("Sydney", "Australia");
        request.setStartDate(start);
        request.setEndDate(end);

        assertThrows(IllegalArgumentException.class, () -> service.createTrip(request, 2L));

        verifyNoInteractions(destinationService, tripRepository, tripMemberRepository, userRepository);
    }

    @ParameterizedTest @ValueSource(ints = {-1, 0, 101, 100000})
    void creationRejectsInvalidGroupSizeBeforeAnyWrites(int people) {
        var request = request("Sydney", "Australia");
        request.setPeople(people);

        assertThrows(IllegalArgumentException.class, () -> service.createTrip(request, 2L));

        verifyNoInteractions(destinationService, tripRepository, tripMemberRepository, userRepository);
    }

    @ParameterizedTest @ValueSource(ints = {1, 100})
    void travellerBoundariesAndUndecidedDatesAreAccepted(int people) {
        canCreate();
        var request = request("Custom place", "Custom country");
        request.setPeople(people);
        request.setStartDate(null);
        request.setEndDate(null);

        Trip trip = service.createTrip(request, 2L);

        assertEquals(people, trip.getGroupSize());
        assertEquals("Dates TBD", trip.getDates());
        assertNull(trip.getRawStartDate());
        assertNull(trip.getRawEndDate());
        assertNeutral(trip);
    }

    @Test void editedChineseAliasesBecomeCanonicalWithoutReplacingCustomTitle() {
        Trip original = existingTrip();
        canEdit(original);
        when(destinationService.findCity("悉尼", "澳洲")).thenReturn(Optional.of(SYDNEY));

        Trip edited = edit(" 悉尼 ", "澳洲", null);

        assertEquals("Sydney", edited.getCity());
        assertEquals("Australia", edited.getCountry());
        assertEquals("Our harbour weekend", edited.getTitle());
        assertPhoto(edited, SYDNEY.photo());
    }

    @Test void changingToAnotherCatalogCityReplacesOldPhotoAndItsAttributionTogether() {
        canEdit(existingTrip());
        when(destinationService.findCity("Kyoto", "Japan")).thenReturn(Optional.of(KYOTO));

        Trip edited = edit("Kyoto", "Japan", null);

        assertEquals("Kyoto", edited.getCity());
        assertEquals("Japan", edited.getCountry());
        assertPhoto(edited, KYOTO.photo());
        assertNotEquals(SYDNEY.photo().url(), edited.getImageUrl());
    }

    @Test void changingToCustomCityClearsPreviousPhotoAttribution() {
        canEdit(existingTrip());
        when(destinationService.findCity("My village", "Australia")).thenReturn(Optional.empty());

        Trip edited = edit("My village", null, null);

        assertEquals("My village", edited.getCity());
        assertNeutral(edited);
    }

    @Test void explicitLandmarkCoverCarriesThatLandmarksCreditRatherThanCityCredit() {
        canEdit(existingTrip());
        mockCatalog();
        DestinationService.Photo landmark = SYDNEY.attractions().getFirst().photo();
        assertNotEquals(SYDNEY.photo().url(), landmark.url());
        assertNotEquals(SYDNEY.photo().sourceUrl(), landmark.sourceUrl());

        Trip edited = edit(null, null, landmark.url());

        assertPhoto(edited, landmark);
    }

    @Test void explicitCatalogCityPhotoFindsMatchingAttributionAcrossTheLibrary() {
        canEdit(existingTrip());
        mockCatalog();

        Trip edited = edit(null, null, KYOTO.photo().url());

        assertPhoto(edited, KYOTO.photo());
    }

    @Test void customCoverNeverInheritsAnUnrelatedPhotographersAttribution() {
        canEdit(existingTrip());
        mockCatalog();
        String customUrl = "https://example.org/my-holiday.jpg";

        Trip edited = edit(null, null, customUrl);

        assertEquals(customUrl, edited.getImageUrl());
        assertNull(edited.getCoverSourceUrl());
        assertNull(edited.getCoverCredit());
        assertNull(edited.getCoverLicense());
    }

    @Test void onlyExactCatalogPhotoUrlsReceiveCatalogAttribution() {
        canEdit(existingTrip());
        mockCatalog();
        String unmatchedUrl = SYDNEY.photo().url() + "&unverified-replacement=true";

        Trip edited = edit(null, null, unmatchedUrl);

        assertEquals(unmatchedUrl, edited.getImageUrl());
        assertNull(edited.getCoverSourceUrl());
        assertNull(edited.getCoverCredit());
        assertNull(edited.getCoverLicense());
    }

    @Test void editingUnrelatedFieldsPreservesChosenCoverAndAttribution() {
        Trip original = existingTrip();
        var landmark = SYDNEY.attractions().getFirst().photo();
        original.setImageUrl(landmark.url());
        original.setCoverSourceUrl(landmark.sourceUrl());
        original.setCoverCredit(landmark.credit());
        original.setCoverLicense(landmark.license());
        canEdit(original);

        Trip edited = service.editTrip(7L, null, "A new title", null, "A$ 2000", null, null, null, null, null, null);

        assertEquals("A new title", edited.getTitle());
        assertEquals("A$ 2000", edited.getBudget());
        assertPhoto(edited, landmark);
        verify(destinationService, never()).catalog();
    }

    @ParameterizedTest @MethodSource("invalidDateRanges")
    void editingRejectsInvalidDatesWithoutMutatingDestinationOrCover(String start, String end) {
        Trip original = existingTrip();
        when(tripRepository.findById(7L)).thenReturn(Optional.of(original));

        assertThrows(IllegalArgumentException.class, () -> service.editTrip(7L, "Kyoto", null, null,
                null, null, KYOTO.photo().url(), start, end, "Japan", null));

        assertEquals("Sydney", original.getCity());
        assertPhoto(original, SYDNEY.photo());
        verify(tripRepository, never()).save(any());
        verifyNoInteractions(destinationService, tripLegRepository);
    }

    @Test void editingOnlyOneDateValidatesAgainstTheExistingOtherDate() {
        Trip original = existingTrip();
        original.setRawStartDate("2026-11-10");
        original.setRawEndDate("2026-11-12");
        when(tripRepository.findById(7L)).thenReturn(Optional.of(original));

        assertThrows(IllegalArgumentException.class, () -> service.editTrip(7L, null, null, null,
                null, null, null, "2026-11-13", null, null, null));

        assertEquals("2026-11-10", original.getRawStartDate());
        assertEquals("2026-11-12", original.getRawEndDate());
        verify(tripRepository, never()).save(any());
    }
}
