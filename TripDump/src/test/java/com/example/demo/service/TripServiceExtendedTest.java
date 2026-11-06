package com.example.demo.service;

import com.example.demo.model.*;
import com.example.demo.repository.*;
import com.example.demo.dto.TripDetailResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TripServiceExtendedTest {
    @Mock DestinationService destinations;
    @Mock TripRepository trips;
    @Mock TripMemberRepository members;
    @Mock InspirationRepository inspirations;
    @Mock ItineraryStopRepository stops;
    @Mock BudgetItemRepository budget;
    @Mock InvitationRepository invitations;
    @Mock UserRepository users;
    @Mock VoteRepository votes;
    @Mock ExpenseRepository expenses;
    @Mock ExpenseShareRepository shares;
    @Mock ChatMessageRepository chat;
    @Mock TripLegRepository legs;
    @Mock GeminiService ai;
    @Mock UploadedMediaAccess media;
    @Mock ObjectMapper mapper;
    @InjectMocks TripService service;

    private static Trip trip() { return Trip.builder().id(5L).city("Sydney").title("Holiday").build(); }
    private static User user() { return User.builder().id(42L).name("A").email("a@example.com").build(); }
    private void existingTrip() { when(trips.findById(5L)).thenReturn(Optional.of(trip())); }

    @Test void fetchesTripsAndReportsMissingDetail() {
        when(trips.findTripsByUserId(42L)).thenReturn(List.of(trip()));
        assertEquals(1, service.getTripsForUser(42L).size());
        assertThrows(IllegalArgumentException.class, () -> service.getTripDetail(99L, 42L));
    }
    @Test void detailRequiresTripMembershipAndAggregatesCounts() {
        existingTrip();
        assertThrows(IllegalStateException.class, () -> service.getTripDetail(5L, 42L));
        TripMember membership = TripMember.builder().user(user()).role("OWNER").build();
        when(members.findByTripId(5L)).thenReturn(List.of(membership));
        Inspiration pending = Inspiration.builder().processingStatus("PENDING").build();
        Inspiration used = Inspiration.builder().processingStatus("USED").build();
        when(inspirations.findByTripIdOrderByCreatedAtDesc(5L)).thenReturn(List.of(pending, used));
        TripDetailResponse result = service.getTripDetail(5L, 42L);
        assertEquals(1, result.getInspirationCount());
        assertEquals(1, result.getUsedInspirationCount());
        assertEquals(1, result.getMemberCount());
        assertEquals("OWNER", result.getMembers().getFirst().getRole());
    }
    @Test void togglesOwedClearedFlag() {
        Trip t = trip();
        when(trips.findById(5L)).thenReturn(Optional.of(t));
        when(trips.save(t)).thenReturn(t);
        assertTrue(service.toggleOwedCleared(5L).isOwedCleared());
        assertFalse(service.toggleOwedCleared(5L).isOwedCleared());
    }
    @Test void activityProposalPersistsTimeAndManualOrigin() {
        existingTrip();
        when(users.findById(42L)).thenReturn(Optional.of(user()));
        when(stops.save(any(ItineraryStop.class))).thenAnswer(call -> call.getArgument(0));
        ItineraryStop newStop = service.proposeActivity(5L, 42L, 2, "09:30", "Museum", "Meet there", null, 90, 12.5, -33.8, 151.2);
        assertEquals("11:00", newStop.getEndTime());
        assertEquals("MANUAL", newStop.getSource());
        assertEquals("ACTIVITY", newStop.getCategory());
        assertEquals(2, newStop.getDayNumber());
    }
    @Test void changingStatusRequiresOwnerAndValidChoice() {
        ItineraryStop stop = ItineraryStop.builder().id(7L).trip(trip()).status("PROPOSED").build();
        when(stops.findById(7L)).thenReturn(Optional.of(stop));
        assertThrows(IllegalStateException.class, () -> service.setItemStatus(7L, "CONFIRMED", 42L));
        when(members.findByTripIdAndUserId(5L, 42L)).thenReturn(Optional.of(TripMember.builder().role("EDITOR").build()));
        assertThrows(IllegalStateException.class, () -> service.setItemStatus(7L, "CONFIRMED", 42L));
        when(members.findByTripIdAndUserId(5L, 42L)).thenReturn(Optional.of(TripMember.builder().role("OWNER").build()));
        assertThrows(IllegalArgumentException.class, () -> service.setItemStatus(7L, "NOT_A_STATUS", 42L));
        when(stops.save(stop)).thenReturn(stop);
        assertEquals("CONFIRMED", service.setItemStatus(7L, "CONFIRMED", 42L).getStatus());
    }
    @Test void movingActivitiesRespectsMembershipAndReorders() {
        when(members.findByTripIdAndUserId(5L, 42L)).thenReturn(Optional.of(TripMember.builder().role("VIEWER").build()));
        assertThrows(IllegalStateException.class, () -> service.moveStop(5L, 7L, "up", 42L));
        when(members.findByTripIdAndUserId(5L, 42L)).thenReturn(Optional.of(TripMember.builder().role("EDITOR").build()));
        assertThrows(IllegalArgumentException.class, () -> service.moveStop(5L, 7L, "sideways", 42L));
        ItineraryStop a = ItineraryStop.builder().id(7L).trip(trip()).dayNumber(1).orderIndex(0).build();
        ItineraryStop b = ItineraryStop.builder().id(8L).trip(trip()).dayNumber(1).orderIndex(1).build();
        when(stops.findById(8L)).thenReturn(Optional.of(b));
        when(stops.findByTripIdAndDayNumberOrderByOrderIndex(5L, 1)).thenReturn(List.of(a, b));
        when(stops.saveAll(anyList())).thenAnswer(call -> call.getArgument(0));
        List<ItineraryStop> result = service.moveStop(5L, 8L, "up", 42L);
        assertEquals(8L, result.getFirst().getId());
        assertEquals(0, b.getOrderIndex());
        assertEquals(1, a.getOrderIndex());
    }
    @Test void stopUpdateRecomputesEndTimeAndClearsCost() {
        ItineraryStop stop = ItineraryStop.builder().id(7L).time("09:00").duration(30).estimatedCostPerPerson(15.0).build();
        when(stops.findById(7L)).thenReturn(Optional.of(stop));
        when(stops.save(stop)).thenReturn(stop);
        ItineraryStop result = service.updateStop(7L, "23:30", "Late dinner", "note", "FOOD", 3, 90, null, true);
        assertEquals("01:00", result.getEndTime());
        assertNull(result.getEstimatedCostPerPerson());
        assertEquals("Late dinner", result.getName());
    }
    @Test void deletingStopAlsoClearsVotes() {
        service.deleteStop(7L);
        verify(votes).deleteByItemId(7L);
        verify(stops).deleteById(7L);
    }
    @Test void inspirationHistoryOnlyIncludesUsedAndClearRemovesReferences() {
        Inspiration used = Inspiration.builder().id(1L).processingStatus("USED").build();
        Inspiration pending = Inspiration.builder().id(2L).processingStatus("PENDING").build();
        when(inspirations.findByTripIdOrderByCreatedAtDesc(5L)).thenReturn(List.of(used, pending));
        assertEquals(List.of(used), service.getInspirationHistory(5L));
        service.clearInspirationHistory(5L);
        verify(stops).clearInspirationReference(1L);
        verify(inspirations).deleteAll(List.of(used));
    }
    @Test void generatedItineraryArchivesCompletedSourcesOnly() {
        existingTrip();
        Inspiration source = Inspiration.builder().id(8L).processingStatus("COMPLETE").build();
        ItineraryStop stop = ItineraryStop.builder().id(7L).inspiration(source).build();
        when(stops.findByTripIdOrderByDayNumberAscOrderIndexAsc(5L)).thenReturn(List.of(stop));
        assertEquals(List.of(stop), service.generateItinerary(5L));
        assertEquals("USED", source.getProcessingStatus());
        verify(inspirations).save(source);
    }
    @Test void noPendingInspirationsReturnsEmptySuggestionList() {
        existingTrip();
        Map<String, Object> result = service.processAllInspirations(5L);
        assertEquals(List.of(), result.get("generatedStops"));
        assertEquals(false, result.get("aiAvailable"));
    }
    @Test void batchRequiresSourceReferencesBeforeSavingAnything() {
        existingTrip();
        when(users.findById(42L)).thenReturn(Optional.of(user()));
        assertThrows(IllegalArgumentException.class, () -> service.addStopsBatch(5L, 42L, List.of()));
        assertThrows(IllegalArgumentException.class, () -> service.addStopsBatch(5L, 42L, List.of(Map.of("name", "Missing source"))));
        verify(stops, never()).save(any());
    }
    @Test void batchRejectsCrossTripInspiration() {
        existingTrip();
        when(users.findById(42L)).thenReturn(Optional.of(user()));
        when(inspirations.findById(8L)).thenReturn(Optional.of(Inspiration.builder().id(8L).trip(Trip.builder().id(99L).build()).processingStatus("PENDING").build()));
        assertThrows(IllegalArgumentException.class, () -> service.addStopsBatch(5L, 42L, List.of(Map.of("sourceInspirationId", 8L, "name", "Museum"))));
        verify(stops, never()).save(any());
    }
    @Test void deletingTripRequiresOwner() {
        existingTrip();
        assertThrows(IllegalStateException.class, () -> service.deleteTrip(5L, 42L));
        when(members.findByTripIdAndUserId(5L, 42L)).thenReturn(Optional.of(TripMember.builder().role("EDITOR").build()));
        assertThrows(IllegalStateException.class, () -> service.deleteTrip(5L, 42L));
        verify(trips, never()).delete(any());
    }
    @Test void ownerDeletionClearsRelatedData() {
        Trip t = trip();
        when(trips.findById(5L)).thenReturn(Optional.of(t));
        when(members.findByTripIdAndUserId(5L, 42L)).thenReturn(Optional.of(TripMember.builder().role("OWNER").build()));
        service.deleteTrip(5L, 42L);
        verify(chat).deleteByTripId(5L);
        verify(stops).deleteByTripId(5L);
        verify(legs).deleteByTripId(5L);
        verify(trips).delete(t);
    }
    @Test void invitationRequiresOwnerAndAcceptableRole() {
        assertThrows(IllegalArgumentException.class, () -> service.inviteFriend(5L, 42L, "new@example.com", "OWNER"));
        existingTrip();
        assertThrows(IllegalStateException.class, () -> service.inviteFriend(5L, 42L, "new@example.com", "EDITOR"));
        when(members.findByTripIdAndUserId(5L, 42L)).thenReturn(Optional.of(TripMember.builder().role("OWNER").build()));
        when(users.findById(42L)).thenReturn(Optional.of(user()));
        when(invitations.save(any(Invitation.class))).thenAnswer(call -> call.getArgument(0));
        Invitation created = service.inviteFriend(5L, 42L, " NEW@example.com ", "viewer");
        assertEquals("new@example.com", created.getEmail());
        assertEquals("VIEWER", created.getRole());
    }
}
