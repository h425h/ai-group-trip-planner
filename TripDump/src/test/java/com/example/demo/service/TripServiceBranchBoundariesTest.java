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

import java.time.LocalDate;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Branches for authorization, editing, activity ordering and failure-safe persistence. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TripServiceBranchBoundariesTest {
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
            .title("Sydney").dates("Nov 2026").budget("A$300")
            .rawStartDate("2026-11-10").rawEndDate("2026-11-12").build(); }
    private static User user(long id) { return User.builder().id(id).email("person"+id+"@example.com").name("Person "+id).build(); }
    private static TripMember member(String role) { return TripMember.builder().trip(trip()).user(user(42)).role(role).build(); }
    private void fixture() {
        when(trips.findById(5L)).thenReturn(Optional.of(trip()));
        when(users.findById(42L)).thenReturn(Optional.of(user(42)));
        when(trips.save(any(Trip.class))).thenAnswer(i -> i.getArgument(0));
        when(stops.save(any(ItineraryStop.class))).thenAnswer(i -> i.getArgument(0));
        when(members.findByTripIdAndUserId(5L, 42L)).thenReturn(Optional.of(member("OWNER")));
    }
    private static CreateTripRequest request(String start, String end) {
        CreateTripRequest r = new CreateTripRequest();
        r.setDestination("Sydney"); r.setCountry("Australia"); r.setPeople(3);
        r.setStartDate(start); r.setEndDate(end);
        return r;
    }

    @Test void createTripValidatesAllDateAndDestinationBoundaries() {
        fixture();
        CreateTripRequest r = request("2026-11-10", "2026-11-12");
        for (String invalid : List.of(" ", "X".repeat(121))) {
            r.setDestination(invalid);
            assertThrows(IllegalArgumentException.class, () -> service.createTrip(r, 42L));
        }
        r.setDestination(null);
        assertThrows(IllegalArgumentException.class, () -> service.createTrip(r, 42L));
        r.setDestination("Sydney");
        for (String[] date : List.of(new String[]{"2026-11-10", null},
                new String[]{null, "2026-11-12"}, new String[]{"2026-11-12", "2026-11-10"},
                new String[]{"bad", "2026-11-12"}, new String[]{"2026-01-01", "2027-01-03"})) {
            r.setStartDate(date[0]); r.setEndDate(date[1]);
            assertThrows(IllegalArgumentException.class, () -> service.createTrip(r, 42L));
        }
        r.setStartDate(null); r.setEndDate(null);
        r.setPeople(101);
        assertThrows(IllegalArgumentException.class, () -> service.createTrip(r, 42L));
        r.setPeople(-1);
        assertThrows(IllegalArgumentException.class, () -> service.createTrip(r, 42L));
        verify(trips, never()).save(any(Trip.class));
    }

    @Test void creationMissingUserFailsAndBlankDatesCanBeDeferred() {
        fixture();
        CreateTripRequest r = request(null, null);
        when(users.findById(42L)).thenReturn(Optional.empty());
        assertThrows(IllegalArgumentException.class, () -> service.createTrip(r, 42L));
        verify(trips).save(argThat(t -> "Dates TBD".equals(t.getDates()) && "Budget TBD".equals(t.getBudget())));
    }

    @Test void detailRequiresMembershipButAllowsAnonymousServerSideLookup() {
        fixture();
        when(members.findByTripId(5L)).thenReturn(List.of(TripMember.builder().user(user(42)).role("OWNER").build()));
        when(inspirations.findByTripIdOrderByCreatedAtDesc(5L)).thenReturn(List.of(
                Inspiration.builder().processingStatus("USED").build(),
                Inspiration.builder().processingStatus("PROCESSING").build()));
        var detail = service.getTripDetail(5L, 42L);
        assertEquals(1, detail.getInspirationCount());
        assertEquals(1, detail.getUsedInspirationCount());
        assertEquals(1, detail.getMemberCount());
        assertNotNull(service.getTripDetail(5L, null));
        assertThrows(IllegalStateException.class, () -> service.getTripDetail(5L, 99L));
        assertThrows(IllegalArgumentException.class, () -> service.getTripDetail(900L, 42L));
    }

    @Test void ownerCanChangeStatusButEditorAndBadStatusesCannot() {
        fixture();
        ItineraryStop stop = ItineraryStop.builder().id(11L).trip(trip()).status("PROPOSED").build();
        when(stops.findById(11L)).thenReturn(Optional.of(stop));
        var saved = service.setItemStatus(11L, "CONFIRMED", 42L);
        assertEquals("CONFIRMED", saved.getStatus());
        assertThrows(IllegalArgumentException.class, () -> service.setItemStatus(11L, null, 42L));
        assertThrows(IllegalArgumentException.class, () -> service.setItemStatus(11L, "UNKNOWN", 42L));
        when(members.findByTripIdAndUserId(5L, 42L)).thenReturn(Optional.of(member("EDITOR")));
        assertThrows(IllegalStateException.class, () -> service.setItemStatus(11L, "DISCARDED", 42L));
        when(members.findByTripIdAndUserId(5L, 42L)).thenReturn(Optional.empty());
        assertThrows(IllegalStateException.class, () -> service.setItemStatus(11L, "CONFIRMED", 42L));
        assertThrows(IllegalArgumentException.class, () -> service.setItemStatus(100L, "CONFIRMED", 42L));
    }

    @Test void activityMoveRejectsInvalidRolesAndDirections() {
        fixture();
        when(members.findByTripIdAndUserId(5L, 42L)).thenReturn(Optional.of(member("VIEWER")));
        assertThrows(IllegalStateException.class, () -> service.moveStop(5L, 11L, "up", 42L));
        when(members.findByTripIdAndUserId(5L, 42L)).thenReturn(Optional.of(member("EDITOR")));
        for (String direction : List.of("sideways", "UP", "")) {
            assertThrows(IllegalArgumentException.class, () -> service.moveStop(5L, 11L, direction, 42L));
        }
        assertThrows(IllegalArgumentException.class, () -> service.moveStop(5L, 11L, "up", 42L));
        when(members.findByTripIdAndUserId(5L, 42L)).thenReturn(Optional.empty());
        assertThrows(IllegalStateException.class, () -> service.moveStop(5L, 11L, "up", 42L));
    }

    @Test void activityMoveHandlesBoundariesAndRenumbersCorrectly() {
        fixture();
        ItineraryStop a = ItineraryStop.builder().id(11L).trip(trip()).dayNumber(1).orderIndex(7).build();
        ItineraryStop b = ItineraryStop.builder().id(12L).trip(trip()).dayNumber(1).orderIndex(9).build();
        when(stops.findById(11L)).thenReturn(Optional.of(a));
        when(stops.findById(12L)).thenReturn(Optional.of(b));
        when(stops.findByTripIdAndDayNumberOrderByOrderIndex(5L, 1)).thenReturn(List.of(b, a));
        when(stops.saveAll(anyList())).thenAnswer(i -> i.getArgument(0));
        assertEquals(List.of(a, b), service.moveStop(5L, 11L, "up", 42L));
        assertEquals(List.of(b, a), service.moveStop(5L, 11L, "down", 42L));
        assertEquals(1, a.getOrderIndex());
        assertEquals(0, b.getOrderIndex());
        Trip foreign = Trip.builder().id(99L).build();
        when(stops.findById(11L)).thenReturn(Optional.of(ItineraryStop.builder().id(11L).trip(foreign).build()));
        assertThrows(IllegalArgumentException.class, () -> service.moveStop(5L, 11L, "up", 42L));
        when(stops.findById(11L)).thenReturn(Optional.of(a));
        when(stops.findByTripIdAndDayNumberOrderByOrderIndex(5L, 1)).thenReturn(List.of());
        assertThrows(IllegalArgumentException.class, () -> service.moveStop(5L, 11L, "up", 42L));
    }

    @Test void updateStopDifferentiatesUnsetNullAndClearAndBadTimes() {
        fixture();
        ItineraryStop original = ItineraryStop.builder().id(11L).time("09:00").duration(60)
                .estimatedCostPerPerson(15.0).note("old").build();
        when(stops.findById(11L)).thenReturn(Optional.of(original));
        service.updateStop(11L, null, null, null, null, null, null, null, false);
        assertEquals(15.0, original.getEstimatedCostPerPerson());
        assertEquals("10:00", original.getEndTime());
        service.updateStop(11L, "11:00", "Museum", "new", "ACTIVITY", 2, 45, 12.5, false);
        assertEquals("11:45", original.getEndTime());
        assertEquals(12.5, original.getEstimatedCostPerPerson());
        assertEquals(2, original.getDayNumber());
        service.updateStop(11L, "bad", null, null, null, null, null, null, true);
        assertNull(original.getEstimatedCostPerPerson());
        assertEquals("11:45", original.getEndTime());
        assertThrows(IllegalArgumentException.class,
                () -> service.updateStop(99L, null, null, null, null, null, null, null, false));
    }

    @Test void proposingManualActivitiesUsesDefaultCategoryAndCalculatesDuration() {
        fixture();
        when(stops.findByTripIdAndDayNumberOrderByOrderIndex(5L, 1)).thenReturn(List.of(
                ItineraryStop.builder().id(11L).orderIndex(3).build()));
        ItineraryStop saved = service.proposeActivity(5L, 42L, 1, "11:00", "Museum", "note",
                null, 45, null, null, null);
        assertEquals(4, saved.getOrderIndex());
        assertEquals("ACTIVITY", saved.getCategory());
        assertEquals("11:45", saved.getEndTime());
        assertEquals("MANUAL", saved.getSource());
        when(stops.findByTripIdAndDayNumberOrderByOrderIndex(5L, 1)).thenReturn(List.of());
        ItineraryStop unscheduled = service.proposeActivity(5L, 42L, 1, null, "Coffee", null,
                "FOOD", null, 5.0, null, null);
        assertEquals(0, unscheduled.getOrderIndex());
        assertNull(unscheduled.getEndTime());
        assertEquals("FOOD", unscheduled.getCategory());
        when(users.findById(42L)).thenReturn(Optional.empty());
        assertThrows(IllegalArgumentException.class, () -> service.proposeActivity(5L, 42L, 1, null, "A", null,
                "FOOD", null, null, null, null));
    }

    @Test void deletingInspirationsChecksMemberAndTripAssociation() {
        fixture();
        Inspiration own = Inspiration.builder().id(33L).trip(trip()).build();
        when(inspirations.findById(33L)).thenReturn(Optional.of(own));
        when(members.findByTripId(5L)).thenReturn(List.of(TripMember.builder().user(user(42)).build()));
        service.deleteInspiration(5L, 33L, 42L);
        verify(stops).clearInspirationReference(33L);
        verify(inspirations).delete(own);
        assertThrows(IllegalArgumentException.class, () -> service.deleteInspiration(5L, 99L, 42L));
        when(inspirations.findById(33L)).thenReturn(Optional.of(Inspiration.builder().id(33L)
                .trip(Trip.builder().id(6L).build()).build()));
        assertThrows(IllegalArgumentException.class, () -> service.deleteInspiration(5L, 33L, 42L));
        when(members.findByTripId(5L)).thenReturn(List.of());
        assertThrows(IllegalStateException.class, () -> service.deleteInspiration(5L, 33L, 42L));
    }

    @Test void invitationValidationCoversRoleOwnerAndDuplicateBranches() {
        fixture();
        when(members.findByTripId(5L)).thenReturn(List.of());
        when(invitations.findByTripId(5L)).thenReturn(List.of());
        when(invitations.save(any(Invitation.class))).thenAnswer(i -> i.getArgument(0));
        var invitation = service.inviteFriend(5L, 42L, " Guest@Example.COM ", null);
        assertEquals("EDITOR", invitation.getRole());
        assertEquals("guest@example.com", invitation.getEmail());
        assertThrows(IllegalArgumentException.class, () -> service.inviteFriend(5L, 42L, "another@example.com", "OWNER"));
        when(members.findByTripIdAndUserId(5L, 42L)).thenReturn(Optional.of(member("VIEWER")));
        assertThrows(IllegalStateException.class, () -> service.inviteFriend(5L, 42L, "another@example.com", "VIEWER"));
        when(members.findByTripIdAndUserId(5L, 42L)).thenReturn(Optional.of(member("OWNER")));
        when(members.findByTripId(5L)).thenReturn(List.of(TripMember.builder().user(
                User.builder().id(9L).email("guest@example.com").build()).build()));
        assertThrows(IllegalArgumentException.class, () -> service.inviteFriend(5L, 42L, "guest@example.com", "VIEWER"));
        when(members.findByTripId(5L)).thenReturn(List.of());
        when(invitations.findByTripId(5L)).thenReturn(List.of(
                Invitation.builder().email("guest@example.com").status("PENDING").build()));
        assertThrows(IllegalArgumentException.class, () -> service.inviteFriend(5L, 42L, "guest@example.com", "VIEWER"));
        when(invitations.findByTripId(5L)).thenReturn(List.of());
        when(users.findById(42L)).thenReturn(Optional.empty());
        assertThrows(IllegalArgumentException.class, () -> service.inviteFriend(5L, 42L, "other@example.com", "EDITOR"));
    }
}
