package com.example.demo.service;

import com.example.demo.dto.CreateTripRequest;
import com.example.demo.model.*;
import com.example.demo.repository.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import tools.jackson.databind.ObjectMapper;

import java.util.*;
import java.util.stream.IntStream;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Business workflow tests: dates, persistence, AI review, conflicts and provenance. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TripServiceDeepCoverageTest {
    @Mock DestinationService destinations;
    @Mock TripRepository trips;
    @Mock TripMemberRepository members;
    @Mock InspirationRepository inspirations;
    @Mock ItineraryStopRepository stops;
    @Mock BudgetItemRepository budgets;
    @Mock InvitationRepository invitations;
    @Mock UserRepository users;
    @Mock VoteRepository votes;
    @Mock ExpenseRepository expenses;
    @Mock ExpenseShareRepository shares;
    @Mock ChatMessageRepository chat;
    @Mock TripLegRepository legs;
    @Mock GeminiService ai;
    @Mock UploadedMediaAccess media;
    @Spy ObjectMapper mapper = new ObjectMapper();
    @InjectMocks TripService service;

    private static Trip trip() { return Trip.builder().id(5L).city("Sydney").country("Australia")
            .dates("November").budget("A$500").rawStartDate("2026-11-10").rawEndDate("2026-11-12").build(); }
    private static User user() { return User.builder().id(42L).email("user@example.com").build(); }
    private void setupTrip() {
        when(trips.findById(5L)).thenReturn(Optional.of(trip()));
        when(users.findById(42L)).thenReturn(Optional.of(user()));
        when(trips.save(any(Trip.class))).thenAnswer(inv -> inv.getArgument(0));
        when(stops.save(any(ItineraryStop.class))).thenAnswer(inv -> inv.getArgument(0));
        when(inspirations.save(any(Inspiration.class))).thenAnswer(inv -> inv.getArgument(0));
    }
    private CreateTripRequest request(String start, String end) {
        CreateTripRequest r = new CreateTripRequest();
        r.setDestination("Sydney"); r.setCountry("Australia"); r.setPeople(3);
        r.setStartDate(start); r.setEndDate(end); r.setBudget("A$500");
        return r;
    }
    private CreateTripRequest.LegInput leg(String city, int start, int end) {
        CreateTripRequest.LegInput leg = new CreateTripRequest.LegInput();
        leg.setCity(city); leg.setStartDay(start); leg.setEndDay(end);
        return leg;
    }

    @Test void creationPersistsOwnerAndMultiCityLegs() {
        setupTrip();
        CreateTripRequest r = request("2026-11-10", "2026-11-12");
        r.setLegs(List.of(leg("Sydney", 1, 2), leg("Canberra", 3, 3)));
        Trip created = service.createTrip(r, 42L);
        assertEquals("Sydney", created.getCity());
        assertEquals("Sydney, your way.", created.getTitle());
        assertEquals(3, created.getGroupSize());
        verify(legs, times(2)).save(any(TripLeg.class));
        verify(members).save(argThat(m -> m.getUser().getId().equals(42L) && "OWNER".equals(m.getRole())));
    }

    @Test void creationRejectsInvalidDateRangesAndLegsBeforeWriting() {
        setupTrip();
        CreateTripRequest r = request("2026-11-12", "2026-11-10");
        assertThrows(IllegalArgumentException.class, () -> service.createTrip(r, 42L));
        r.setStartDate("bad"); r.setEndDate("2026-11-12");
        assertThrows(IllegalArgumentException.class, () -> service.createTrip(r, 42L));
        r.setStartDate("2026-11-10"); r.setEndDate(null);
        assertThrows(IllegalArgumentException.class, () -> service.createTrip(r, 42L));
        r.setEndDate("2026-11-12"); r.setPeople(0);
        assertThrows(IllegalArgumentException.class, () -> service.createTrip(r, 42L));
        r.setPeople(3); r.setLegs(List.of(leg("Canberra", 3, 4)));
        assertThrows(IllegalArgumentException.class, () -> service.createTrip(r, 42L));
        r.setLegs(IntStream.range(0, 21).mapToObj(i -> leg("Sydney", 1, 1)).toList());
        assertThrows(IllegalArgumentException.class, () -> service.createTrip(r, 42L));
        verify(trips, never()).save(any());
    }

    @Test void editingTripReplacesLegsAndUnassignsActivitiesOutsideShortenedRange() {
        setupTrip();
        ItineraryStop tooLate = ItineraryStop.builder().id(8L).dayNumber(8).build();
        ItineraryStop inRange = ItineraryStop.builder().id(9L).dayNumber(2).build();
        when(stops.findByTripIdOrderByDayNumberAscOrderIndexAsc(5L)).thenReturn(List.of(tooLate, inRange));
        Trip updated = service.editTrip(5L, "Melbourne", "New title", "Nov 10-11", "A$300", "Planning",
                null, "2026-11-10", "2026-11-11", "Australia", List.of(leg("Melbourne", 1, 2)));
        assertEquals("Melbourne", updated.getCity());
        assertEquals("New title", updated.getTitle());
        assertEquals(0, tooLate.getDayNumber());
        assertEquals(2, inRange.getDayNumber());
        verify(legs).deleteByTripId(5L);
        verify(legs).save(any(TripLeg.class));
        verify(stops).save(tooLate);
        assertEquals("/images/custom-destination.svg", updated.getImageUrl());
    }

    @Test void editingRejectsMalformedLegsAndCityNames() {
        setupTrip();
        assertThrows(IllegalArgumentException.class, () -> service.editTrip(5L, " ", null, null, null,
                null, null, null, null, null, null));
        assertThrows(IllegalArgumentException.class, () -> service.editTrip(5L, "Sydney", null, null, null,
                null, null, null, null, null, List.of(leg("", 1, 2))));
        assertThrows(IllegalArgumentException.class, () -> service.editTrip(5L, null, null, null, null,
                null, null, "2026-11-12", "2026-11-10", null, null));
        verify(trips, never()).save(any());
    }

    @Test void smartAddArchivesSuccessfulAiSuggestionWithReviewMetadata() {
        setupTrip();
        when(ai.isAvailable()).thenReturn(true);
        when(ai.processInspiration(any(), any(), any(), any(), any(), any(), any())).thenReturn(
                "[{\"name\":\"Sunset walk\",\"time\":\"10:00\",\"duration\":90,\"confidence\":\"LOW\","
                + "\"note\":\"Please check\",\"estimatedCostPerPerson\":15,\"latitude\":-33.8,\"longitude\":151.2}]");
        Map<String, Object> result = service.smartAddInspiration(5L, 42L, "TEXT", "Beach", "Sunset");
        assertEquals(true, result.get("aiAvailable"));
        assertEquals(1, ((List<?>) result.get("generatedStops")).size());
        Inspiration saved = (Inspiration) result.get("inspiration");
        assertEquals("COMPLETE", saved.getProcessingStatus());
        verify(stops).save(argThat(s -> "MISC".equals(s.getCategory())
                && "11:30".equals(s.getEndTime()) && s.getNote().startsWith("[Needs review]")));
    }

    @Test void smartAddDefersProcessingWithoutProviderAndPreservesFailure() {
        setupTrip();
        Map<String, Object> offline = service.smartAddInspiration(5L, 42L, "TEXT", "Art museum", "");
        assertEquals(false, offline.get("aiAvailable"));
        assertEquals("PENDING", ((Inspiration) offline.get("inspiration")).getProcessingStatus());
        when(ai.isAvailable()).thenReturn(true);
        when(ai.processInspiration(any(), any(), any(), any(), any(), any(), any()))
                .thenThrow(new AiServiceException("AI temporarily unavailable"));
        Map<String, Object> failed = service.smartAddInspiration(5L, 42L, "TEXT", "Art museum", "");
        assertEquals("FAILED", ((Inspiration) failed.get("inspiration")).getProcessingStatus());
        assertTrue(failed.containsKey("aiError"));
        verify(stops, never()).save(any());
    }

    @Test void untrustedImageCannotBecomeAnInspiration() {
        assertThrows(IllegalArgumentException.class,
                () -> service.addInspiration(5L, 42L, "IMAGE", "file-not-on-this-trip", ""));
        verify(inspirations, never()).save(any());
        setupTrip();
        when(media.belongsToTrip("upload-7", 5L)).thenReturn(true);
        when(inspirations.save(any())).thenAnswer(inv -> inv.getArgument(0));
        Inspiration accepted = service.addInspiration(5L, 42L, "IMAGE", "upload-7", "Photo");
        assertEquals("PENDING", accepted.getProcessingStatus());
    }

    @Test void pendingBatchTransformsAiOutputWithoutPersistingUntilApproved() {
        setupTrip();
        Inspiration pending = Inspiration.builder().id(7L).trip(trip()).type("TEXT").content("Harbour").processingStatus("PENDING").build();
        when(inspirations.findByTripIdOrderByCreatedAtDesc(5L)).thenReturn(List.of(pending));
        when(ai.isAvailable()).thenReturn(true);
        when(ai.processMultipleInspirations(anyList(), any(), any(), any(), any())).thenReturn(
                "[{\"sourceIndex\":1,\"name\":\"Harbour walk\",\"time\":\"08:00\",\"confidence\":\"LOW\","
                + "\"duration\":60,\"estimatedCostPerPerson\":10,\"suggestedDay\":2,\"latitude\":-33.8,\"longitude\":151.2}]");
        Map<String, Object> result = service.processAllInspirations(5L);
        List<?> previews = (List<?>) result.get("generatedStops");
        assertEquals(1, previews.size());
        assertEquals(7L, ((Map<?, ?>) previews.getFirst()).get("sourceInspirationId"));
        assertEquals("PROCESSING", pending.getProcessingStatus());
        verify(stops, never()).save(any());
    }

    @Test void savingReviewedBatchPreservesProvenanceAndDisplacesConflictingAiFills() {
        setupTrip();
        Inspiration pending = Inspiration.builder().id(7L).trip(trip()).processingStatus("PROCESSING").build();
        when(inspirations.findById(7L)).thenReturn(Optional.of(pending));
        ItineraryStop previous = ItineraryStop.builder().id(11L).trip(trip()).dayNumber(2).time("08:30")
                .duration(45).source("AI").status("PROPOSED").build();
        when(stops.findByTripIdAndDayNumberOrderByOrderIndex(5L, 2)).thenReturn(List.of(previous));
        Map<String, Object> selection = new HashMap<>();
        selection.put("sourceInspirationId", 7L); selection.put("name", "Sunrise");
        selection.put("dayNumber", 2); selection.put("time", "08:00");
        selection.put("duration", 90); selection.put("estimatedCostPerPerson", 10.0);
        selection.put("latitude", -33.8); selection.put("longitude", 151.2);
        List<ItineraryStop> created = service.addStopsBatch(5L, 42L, List.of(selection));
        assertEquals("AI", created.getFirst().getSource());
        assertEquals("09:30", created.getFirst().getEndTime());
        assertEquals(pending, created.getFirst().getInspiration());
        assertEquals("USED", pending.getProcessingStatus());
        assertEquals(0, previous.getDayNumber());
    }

    @Test void fillDayReplacesOnlyUnconfirmedAiStops() {
        setupTrip();
        when(ai.isAvailable()).thenReturn(true);
        ItineraryStop oldAi = ItineraryStop.builder().id(11L).trip(trip()).dayNumber(2)
                .time("09:00").name("Old AI plan").category("ACTIVITY").source("AI").status("PROPOSED").build();
        ItineraryStop manual = ItineraryStop.builder().id(12L).trip(trip()).dayNumber(2)
                .time("12:00").name("Lunch").category("FOOD").source("MANUAL").status("CONFIRMED").build();
        ItineraryStop otherDay = ItineraryStop.builder().id(13L).trip(trip()).dayNumber(1)
                .name("Opera House").source("MANUAL").build();
        when(stops.findByTripIdAndDayNumberOrderByOrderIndex(5L, 2)).thenReturn(List.of(oldAi, manual));
        when(stops.findByTripIdOrderByDayNumberAscOrderIndexAsc(5L)).thenReturn(List.of(oldAi, manual, otherDay));
        when(ai.fillDayGaps(any(), eq(2), any(), any(), any(), any(), any())).thenReturn(
                "[{\"name\":\"New museum\",\"time\":\"09:30\",\"duration\":90,\"category\":\"ACTIVITY\",\"estimatedCostPerPerson\":25}]");
        service.fillDay(5L, 2, "More museums");
        verify(votes).deleteByItemId(11L);
        verify(stops).delete(oldAi);
        verify(stops).save(argThat(s -> "New museum".equals(s.getName()) && "11:00".equals(s.getEndTime())));
        verify(stops, never()).delete(manual);
    }

    @Test void fillDayRetainsPreviousSuggestionsOnBadResponse() {
        setupTrip();
        when(ai.isAvailable()).thenReturn(true);
        ItineraryStop oldAi = ItineraryStop.builder().id(11L).trip(trip()).dayNumber(2)
                .source("AI").status("PROPOSED").build();
        when(stops.findByTripIdAndDayNumberOrderByOrderIndex(5L, 2)).thenReturn(List.of(oldAi));
        when(ai.fillDayGaps(any(), eq(2), any(), any(), any(), any(), any())).thenReturn("not JSON");
        assertThrows(AiServiceException.class, () -> service.fillDay(5L, 2, null));
        verify(stops, never()).delete(any());
    }

    @Test void replaceSingleItemUsesAiResultButRetainsStopIdentity() {
        setupTrip();
        ItineraryStop old = ItineraryStop.builder().id(11L).trip(trip()).dayNumber(2).source("MANUAL")
                .name("Beach").category("ACTIVITY").time("09:00").duration(60).status("CONFIRMED").build();
        when(stops.findById(11L)).thenReturn(Optional.of(old));
        when(stops.findByTripIdAndDayNumberOrderByOrderIndex(5L, 2)).thenReturn(List.of(old));
        when(ai.suggestReplacement(any(), eq(2), any(), any(), any(), any(), any())).thenReturn(
                "{\"name\":\"Art Gallery\",\"note\":\"Indoor\",\"time\":\"11:00\",\"duration\":75,\"estimatedCostPerPerson\":15}");
        ItineraryStop result = service.replaceItineraryItem(5L, 11L, "No sun", null);
        assertEquals(11L, result.getId());
        assertEquals("Art Gallery", result.getName());
        assertEquals("PROPOSED", result.getStatus());
        assertEquals("12:15", result.getEndTime());
    }

    @Test void replacementPreviewDoesNotWriteActivities() {
        setupTrip();
        when(ai.suggestReplacement(any(), eq(1), any(), any(), any(), any(), any())).thenReturn(
                "[{\"name\":\"Art Gallery\",\"note\":\"Indoor\"}]");
        Map<String, Object> suggestion = service.suggestReplacementWithoutSave(
                5L, "Beach", "Too hot", "ACTIVITY", "09:00", "Indoor", "Bad option");
        assertEquals("Art Gallery", suggestion.get("name"));
        verify(stops, never()).save(any());
    }

    @Test void deletingInspirationRejectsForeignRecordsAndRemovesValidReferences() {
        Trip foreign = Trip.builder().id(9L).build();
        when(members.findByTripId(5L)).thenReturn(List.of(TripMember.builder().user(user()).build()));
        when(inspirations.findById(7L)).thenReturn(Optional.of(Inspiration.builder().id(7L).trip(foreign).build()));
        assertThrows(IllegalArgumentException.class, () -> service.deleteInspiration(5L, 7L, 42L));
        Inspiration local = Inspiration.builder().id(7L).trip(trip()).build();
        when(inspirations.findById(7L)).thenReturn(Optional.of(local));
        service.deleteInspiration(5L, 7L, 42L);
        verify(stops).clearInspirationReference(7L);
        verify(inspirations).delete(local);
    }
}
