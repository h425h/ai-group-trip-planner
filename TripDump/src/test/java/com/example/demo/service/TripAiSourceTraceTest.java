package com.example.demo.service;

import com.example.demo.model.*;
import com.example.demo.repository.*;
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
class TripAiSourceTraceTest {
    @Mock TripRepository tripRepository;
    @Mock UserRepository userRepository;
    @Mock InspirationRepository inspirationRepository;
    @Mock ItineraryStopRepository itineraryStopRepository;
    @Mock TripLegRepository tripLegRepository;
    @Mock GeminiService geminiService;
    @Spy ObjectMapper objectMapper = new ObjectMapper();
    @InjectMocks TripService service;

    private Trip trip(Long id) {
        return Trip.builder().id(id).city("Sydney").dates("October").budget("AUD 100").build();
    }

    @Test
    void multiInspirationSuggestionKeepsCorrectSourceId() {
        Trip t = trip(1L);
        Inspiration first = Inspiration.builder().id(10L).trip(t).type("TEXT")
                .content("Museum").processingStatus("PENDING").build();
        Inspiration second = Inspiration.builder().id(11L).trip(t).type("TEXT")
                .content("Coffee").processingStatus("PENDING").build();
        when(tripRepository.findById(1L)).thenReturn(Optional.of(t));
        when(inspirationRepository.findByTripIdOrderByCreatedAtDesc(1L)).thenReturn(List.of(first, second));
        when(geminiService.isAvailable()).thenReturn(true);
        when(geminiService.processMultipleInspirations(anyList(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn("[{\"sourceIndex\":2,\"name\":\"Coffee shop\",\"time\":\"10:00\"}]");

        var result = service.processAllInspirations(1L);
        var suggestions = (List<?>) result.get("generatedStops");
        assertEquals(1, suggestions.size());
        assertEquals(11L, ((Map<?, ?>) suggestions.get(0)).get("sourceInspirationId"));
        assertEquals("PROCESSING", first.getProcessingStatus());
        assertEquals("PROCESSING", second.getProcessingStatus());
    }

    @Test
    void missingSourceIndexDoesNotProduceUntraceableSuggestion() {
        Trip t = trip(1L);
        Inspiration first = Inspiration.builder().id(10L).trip(t).type("TEXT")
                .content("Museum").processingStatus("PENDING").build();
        when(tripRepository.findById(1L)).thenReturn(Optional.of(t));
        when(inspirationRepository.findByTripIdOrderByCreatedAtDesc(1L)).thenReturn(List.of(first));
        when(geminiService.isAvailable()).thenReturn(true);
        when(geminiService.processMultipleInspirations(anyList(), anyString(), anyString(), anyString(), anyString()))
                .thenReturn("[{\"name\":\"Museum\"}]");
        var result = service.processAllInspirations(1L);
        assertTrue(((List<?>) result.get("generatedStops")).isEmpty());
        assertTrue(result.containsKey("aiError"));
        verify(itineraryStopRepository, never()).save(any());
    }

    @Test
    void batchLinksStopToReviewedSourceAndArchivesOnlyThatSource() {
        Trip t = trip(1L);
        Inspiration used = Inspiration.builder().id(10L).trip(t).type("TEXT")
                .content("Museum").processingStatus("PROCESSING").build();
        when(tripRepository.findById(1L)).thenReturn(Optional.of(t));
        when(userRepository.findById(3L)).thenReturn(Optional.of(User.builder().id(3L).build()));
        when(inspirationRepository.findById(10L)).thenReturn(Optional.of(used));
        when(itineraryStopRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        var result = service.addStopsBatch(1L, 3L, List.of(Map.of("sourceInspirationId", 10,
                "name", "Museum visit", "time", "10:00", "dayNumber", 1)));
        assertEquals(used, result.get(0).getInspiration());
        assertEquals(10L, result.get(0).getSourceInspirationId());
        assertEquals("AI", result.get(0).getSource());
        assertEquals("USED", used.getProcessingStatus());
        verify(inspirationRepository, times(1)).save(used);
        verify(inspirationRepository, never()).findByTripIdOrderByCreatedAtDesc(anyLong());
    }

    @Test
    void itineraryViewArchivesOnlyLinkedCompletedInspirations() {
        Trip t = trip(1L);
        Inspiration relevant = Inspiration.builder().id(10L).trip(t).type("TEXT")
                .content("Museum").processingStatus("COMPLETE").build();
        ItineraryStop saved = ItineraryStop.builder().id(1L).trip(t).inspiration(relevant).build();
        when(tripRepository.findById(1L)).thenReturn(Optional.of(t));
        when(itineraryStopRepository.findByTripIdOrderByDayNumberAscOrderIndexAsc(1L))
                .thenReturn(List.of(saved));
        assertEquals(List.of(saved), service.generateItinerary(1L));
        assertEquals("USED", relevant.getProcessingStatus());
        verify(inspirationRepository).save(relevant);
        verify(inspirationRepository, never()).findByTripIdOrderByCreatedAtDesc(anyLong());
    }

    @Test
    void crossTripSourceCannotBeSavedOrArchived() {
        Trip t = trip(1L);
        Inspiration foreign = Inspiration.builder().id(88L).trip(trip(2L))
                .type("TEXT").processingStatus("PROCESSING").build();
        when(tripRepository.findById(1L)).thenReturn(Optional.of(t));
        when(userRepository.findById(3L)).thenReturn(Optional.of(User.builder().id(3L).build()));
        when(inspirationRepository.findById(88L)).thenReturn(Optional.of(foreign));
        assertThrows(IllegalArgumentException.class, () -> service.addStopsBatch(1L, 3L,
                List.of(Map.of("sourceInspirationId", 88, "name", "Bad"))));
        verify(itineraryStopRepository, never()).save(any());
        verify(inspirationRepository, never()).save(any());
    }
}
