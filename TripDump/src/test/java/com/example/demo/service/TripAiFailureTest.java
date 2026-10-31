package com.example.demo.service;

import com.example.demo.model.Inspiration;
import com.example.demo.model.ItineraryStop;
import com.example.demo.model.Trip;
import com.example.demo.model.User;
import com.example.demo.repository.InspirationRepository;
import com.example.demo.repository.ItineraryStopRepository;
import com.example.demo.repository.TripLegRepository;
import com.example.demo.repository.TripRepository;
import com.example.demo.repository.UserRepository;
import com.example.demo.repository.VoteRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TripAiFailureTest {
    @Mock TripRepository tripRepository;
    @Mock UserRepository userRepository;
    @Mock InspirationRepository inspirationRepository;
    @Mock ItineraryStopRepository itineraryStopRepository;
    @Mock TripLegRepository tripLegRepository;
    @Mock VoteRepository voteRepository;
    @Mock GeminiService geminiService;
    @Spy ObjectMapper objectMapper = new ObjectMapper();
    @InjectMocks TripService tripService;

    private Trip trip() {
        return Trip.builder().id(1L).city("Sydney").dates("October").budget("A$100").build();
    }

    @Test
    void providerFailurePreservesInspirationForRetryAndDoesNotReportComplete() {
        when(tripRepository.findById(1L)).thenReturn(Optional.of(trip()));
        when(userRepository.findById(2L)).thenReturn(Optional.of(User.builder().id(2L).build()));
        when(inspirationRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(geminiService.isAvailable()).thenReturn(true);
        when(geminiService.processInspiration(anyString(), anyString(), anyString(), anyString(), anyString(), anyString(), anyString()))
                .thenThrow(new AiServiceException("OpenAI's rate limit was reached."));

        Map<String, Object> result = tripService.smartAddInspiration(1L, 2L, "TEXT", "Harbour walk", "");

        assertEquals("FAILED", ((Inspiration) result.get("inspiration")).getProcessingStatus());
        assertTrue(result.get("aiError").toString().contains("rate limit"));
        assertEquals(List.of(), result.get("generatedStops"));
        verify(itineraryStopRepository, never()).save(any());
    }

    @Test
    void failedInspirationsAreIncludedInNextProcessingAttempt() {
        when(tripRepository.findById(1L)).thenReturn(Optional.of(trip()));
        Inspiration failed = Inspiration.builder().type("TEXT").content("Harbour walk")
                .processingStatus("FAILED").build();
        when(inspirationRepository.findByTripIdOrderByCreatedAtDesc(1L)).thenReturn(List.of(failed));
        when(geminiService.isAvailable()).thenReturn(true);
        when(geminiService.processMultipleInspirations(anyList(), anyString(), anyString(), anyString(), anyString())).thenReturn("[]");

        Map<String, Object> result = tripService.processAllInspirations(1L);

        verify(geminiService).processMultipleInspirations(argThat(inputs -> inputs.size() == 1
                && "Harbour walk".equals(inputs.get(0).get("content"))), eq("Sydney"), eq("October"), eq("AUD"), anyString());
        assertFalse(result.containsKey("aiError"));
    }

    @Test
    void missingConfigurationLeavesInspirationPending() {
        when(tripRepository.findById(1L)).thenReturn(Optional.of(trip()));
        when(userRepository.findById(2L)).thenReturn(Optional.of(User.builder().id(2L).build()));
        when(inspirationRepository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(geminiService.isAvailable()).thenReturn(false);

        Map<String, Object> result = tripService.smartAddInspiration(1L, 2L, "TEXT", "Harbour walk", "");

        assertEquals("PENDING", ((Inspiration) result.get("inspiration")).getProcessingStatus());
        assertEquals(false, result.get("aiAvailable"));
        verify(itineraryStopRepository, never()).save(any());
    }

    @Test
    void failedDayRegenerationDoesNotDeleteExistingSuggestions() {
        when(tripRepository.findById(1L)).thenReturn(Optional.of(trip()));
        ItineraryStop previous = ItineraryStop.builder().id(3L).dayNumber(1).source("AI").status("PROPOSED").build();
        when(itineraryStopRepository.findByTripIdAndDayNumberOrderByOrderIndex(1L, 1)).thenReturn(List.of(previous));
        when(geminiService.isAvailable()).thenReturn(true);
        when(geminiService.fillDayGaps(anyString(), eq(1), anyString(), isNull(), anyString(), anyString(), isNull()))
                .thenThrow(new AiServiceException("OpenAI is unavailable."));

        assertThrows(AiServiceException.class, () -> tripService.fillDay(1L, 1, null));

        verify(itineraryStopRepository, never()).delete(any());
        verifyNoInteractions(voteRepository);
    }
}
