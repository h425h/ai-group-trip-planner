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

/** Tests AI-generated field defaults, source provenance and failure atomicity. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TripServiceAiDecisionBranchesTest {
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
    private Trip trip() { return Trip.builder().id(5L).city("Sydney").dates("November")
            .budget("NZ$800").build(); }
    private void fixture() {
        when(trips.findById(5L)).thenReturn(Optional.of(trip()));
        when(users.findById(8L)).thenReturn(Optional.of(User.builder().id(8L).build()));
        when(inspirations.save(any(Inspiration.class))).thenAnswer(i -> i.getArgument(0));
        when(stops.save(any(ItineraryStop.class))).thenAnswer(i -> i.getArgument(0));
        when(ai.isAvailable()).thenReturn(true);
    }

    @Test void singleInputHandlesBothSparseAndDetailedResultsBeforeSaving() {
        fixture();
        when(ai.processInspiration(any(),any(),any(),any(),any(),any(),any())).thenReturn("""
                [{"name":"Small cafe","confidence":"LOW","note":"Check hours","suggestedDay":2,
                  "estimatedCostPerPerson":8.5,"latitude":-33.86,"longitude":151.2,
                  "locationWarning":"Other city","travelOptions":"train","suggestedCity":"Canberra"},
                 {"name":"City walk","time":"10:00","duration":60,"category":"ACTIVITY"}]
                """);
        var result = service.smartAddInspiration(5L,8L,"TEXT","Lunch and a walk","");
        assertEquals(2, ((List<?>)result.get("generatedStops")).size());
        assertEquals("COMPLETE", ((Inspiration)result.get("inspiration")).getProcessingStatus());
        verify(stops).save(argThat(s -> "MISC".equals(s.getCategory()) && s.getEndTime() == null
                && s.getNote().contains("Needs review") && s.getDayNumber() == 2));
        verify(stops).save(argThat(s -> "ACTIVITY".equals(s.getCategory()) && "11:00".equals(s.getEndTime())));
        verify(stops, times(2)).save(any(ItineraryStop.class));
    }

    @Test void singleInputDistinguishesNullResultFromInvalidResult() {
        fixture();
        when(ai.processInspiration(any(),any(),any(),any(),any(),any(),any())).thenReturn(null, "not valid JSON");
        var noOutput = service.smartAddInspiration(5L,8L,"TEXT","Museum",null);
        assertEquals("PROCESSING", ((Inspiration)noOutput.get("inspiration")).getProcessingStatus());
        var malformed = service.smartAddInspiration(5L,8L,"TEXT","Museum",null);
        assertEquals("FAILED", ((Inspiration)malformed.get("inspiration")).getProcessingStatus());
        assertTrue(malformed.containsKey("aiError"));
        verify(stops, never()).save(any());
    }

    @Test void batchRejectsUntraceableSourceIndexesAndRetainsExistingActivities() {
        fixture();
        Inspiration first = Inspiration.builder().id(7L).trip(trip()).type("TEXT")
                .content("Coffee").processingStatus("PENDING").build();
        Inspiration other = Inspiration.builder().id(8L).trip(trip()).type("TEXT")
                .content("Museum").processingStatus("FAILED").build();
        when(inspirations.findByTripIdOrderByCreatedAtDesc(5L)).thenReturn(List.of(first,other));
        when(ai.processMultipleInspirations(anyList(),any(),any(),any(),any())).thenReturn(
                "[{\"sourceIndex\":0,\"name\":\"unsupported\"}]",
                "[{\"sourceIndex\":3,\"name\":\"unsupported\"}]",
                "not JSON");
        for (int i=0;i<3;i++) {
            var result = service.processAllInspirations(5L);
            assertTrue(result.containsKey("aiError"));
            assertTrue(((List<?>)result.get("generatedStops")).isEmpty());
        }
        verify(stops, never()).save(any());
    }

    @Test void batchBuildsBothMinimalAndFullSuggestionsWithoutWritingUntilApproval() {
        fixture();
        Inspiration first = Inspiration.builder().id(7L).trip(trip()).type("TEXT")
                .content("Coffee").processingStatus("PROCESSING").build();
        when(inspirations.findByTripIdOrderByCreatedAtDesc(5L)).thenReturn(List.of(first));
        when(ai.processMultipleInspirations(anyList(),any(),any(),any(),any())).thenReturn("""
                [{"sourceIndex":1,"name":"Cafe"},
                 {"sourceIndex":1,"name":"Hike","confidence":"LOW","note":"Check access",
                 "estimatedCostPerPerson":20,"suggestedDay":2,"latitude":-33.8,"longitude":151.2,
                 "locationWarning":"Further out","travelOptions":"train","suggestedCity":"Blue Mountains"}]
                """);
        var result = service.processAllInspirations(5L);
        assertEquals(2, ((List<?>)result.get("generatedStops")).size());
        assertEquals("PROCESSING", first.getProcessingStatus());
        verify(stops, never()).save(any());
    }

    @Test void replacementParsingRejectsEmptyArraysNullResponsesAndMalformedJson() {
        fixture();
        when(ai.suggestReplacement(any(),anyInt(),any(),any(),any(),any(),any())).thenReturn(
                "[]", null, "not json", "{\"name\":\"Indoor museum\"}");
        for (int i=0;i<3;i++) {
            assertThrows(IllegalArgumentException.class,
                    () -> service.suggestReplacementWithoutSave(5L,"Beach",null,"ACTIVITY",null,null,null));
        }
        assertEquals("Indoor museum", service.suggestReplacementWithoutSave(5L,"Beach",null,
                "ACTIVITY",null,null,null).get("name"));
        verify(stops, never()).save(any());
    }
}
