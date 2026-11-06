package com.example.demo.service;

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
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Regression coverage for AI replacement defaults and non-degradation of confirmed/manual activities. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TripServiceReplacementDecisionMatrixTest {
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
    private Trip trip() { return Trip.builder().id(5L).city("Sydney").budget("C$100").build(); }
    private void fixture() {
        when(trips.findById(5L)).thenReturn(Optional.of(trip()));
        when(stops.save(any(ItineraryStop.class))).thenAnswer(i -> i.getArgument(0));
        when(ai.isAvailable()).thenReturn(true);
    }
    private ItineraryStop stop(long id, int day, String source, String status, String time, Integer duration) {
        return ItineraryStop.builder().id(id).trip(trip()).dayNumber(day).source(source).status(status)
                .time(time).duration(duration).name("Item " + id).category("ACTIVITY").build();
    }

    @Test void newManualActivityDisplacesOnlyOverlappingUnconfirmedAiSuggestions() {
        fixture();
        when(users.findById(8L)).thenReturn(Optional.of(User.builder().id(8L).build()));
        ItineraryStop aiOverlap = stop(11L,1,"AI","PROPOSED","09:00",60);
        ItineraryStop aiFuture = stop(12L,1,"AI","PROPOSED","16:00",60);
        ItineraryStop confirmed = stop(13L,1,"AI","CONFIRMED","09:30",60);
        ItineraryStop human = stop(14L,1,"MANUAL","PROPOSED","09:40",60);
        ItineraryStop unscheduled = stop(15L,1,"AI","PROPOSED",null,60);
        when(stops.findByTripIdAndDayNumberOrderByOrderIndex(5L,1))
                .thenReturn(List.of(aiOverlap,aiFuture,confirmed,human,unscheduled));
        service.proposeActivity(5L,8L,1,"09:45","Extra stop","Review",null,null,null,null,null);
        assertEquals(0, aiOverlap.getDayNumber());
        assertEquals(1, aiFuture.getDayNumber());
        assertEquals(1, confirmed.getDayNumber());
        assertEquals(1, human.getDayNumber());
        assertEquals(1, unscheduled.getDayNumber());
        verify(stops).save(aiOverlap);
        verify(stops, never()).save(aiFuture);
    }

    @Test void alreadyAcceptedActivitiesSurviveEmptyOrUnavailableAiDayFill() {
        fixture();
        ItineraryStop oldAi = stop(11L,2,"AI","PROPOSED","09:00",60);
        ItineraryStop confirmed = stop(12L,2,"AI","CONFIRMED","12:00",60);
        ItineraryStop manual = stop(13L,2,"MANUAL","PROPOSED",null,null);
        when(stops.findByTripIdAndDayNumberOrderByOrderIndex(5L,2)).thenReturn(List.of(oldAi,confirmed,manual));
        when(stops.findByTripIdOrderByDayNumberAscOrderIndexAsc(5L)).thenReturn(List.of(
                oldAi, confirmed, manual, stop(14L,3,"MANUAL","PROPOSED","15:00",30)));
        when(ai.fillDayGaps(any(),eq(2),any(),any(),any(),any(),any())).thenReturn("[]", null);
        assertEquals(3, service.fillDay(5L,2,null).size());
        assertEquals(3, service.fillDay(5L,2,"Museums").size());
        verify(stops, never()).delete(oldAi);
        verify(stops, never()).delete(manual);
    }

    @Test void dayFillDefaultsMissingNumbersWithoutAssigningInventedCoordinates() {
        fixture();
        when(stops.findByTripIdAndDayNumberOrderByOrderIndex(5L,1)).thenReturn(List.of());
        when(ai.fillDayGaps(any(),eq(1),any(),any(),any(),any(),any())).thenReturn(
                "[{\"name\":\"Museum\"},{\"name\":\"Garden\",\"time\":\"10:00\",\"duration\":90}]" );
        assertTrue(service.fillDay(5L,1,null).isEmpty());
        verify(stops, times(2)).save(any(ItineraryStop.class));
        verify(stops).save(argThat(s -> "Museum".equals(s.getName()) && s.getDuration() == null
                && s.getLatitude() == null && s.getLongitude() == null));
        verify(stops).save(argThat(s -> "Garden".equals(s.getName()) && "11:30".equals(s.getEndTime())));
    }

    @Test void replacementsHandleOptionalFieldsAndRejectUnparseableOrMissingResults() {
        fixture();
        ItineraryStop old = stop(11L,2,"MANUAL","CONFIRMED",null,null);
        when(stops.findById(11L)).thenReturn(Optional.of(old));
        when(stops.findByTripIdAndDayNumberOrderByOrderIndex(5L,2)).thenReturn(List.of(old,
                stop(12L,2,"AI","PROPOSED",null,null)));
        when(ai.suggestReplacement(any(),eq(2),any(),any(),any(),any(),any())).thenReturn(
                null, "not-json", "{\"name\":\"New stop\",\"time\":\"12:00\",\"duration\":45,\"latitude\":-33.85,\"longitude\":151.22}");
        assertThrows(IllegalStateException.class, () -> service.replaceItineraryItem(5L,11L,null,null));
        assertThrows(IllegalStateException.class, () -> service.replaceItineraryItem(5L,11L,null,null));
        ItineraryStop replaced = service.replaceItineraryItem(5L,11L,null,null);
        assertEquals("New stop", replaced.getName());
        assertEquals("12:45", replaced.getEndTime());
        assertEquals(Double.valueOf(-33.85), replaced.getLatitude());
    }
}
