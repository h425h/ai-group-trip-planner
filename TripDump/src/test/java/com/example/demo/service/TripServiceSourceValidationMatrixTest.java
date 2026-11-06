package com.example.demo.service;

import com.example.demo.dto.*;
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
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Exact JaCoCo gaps: source validation, multi-city routing and currency normalization. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TripServiceSourceValidationMatrixTest {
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
    private Trip trip() { return Trip.builder().id(5L).city("Sydney").country("Australia")
            .budget("A$500").rawStartDate("2026-11-10").rawEndDate("2026-11-12").build(); }
    private void fixture() {
        when(trips.findById(5L)).thenReturn(Optional.of(trip()));
        when(users.findById(8L)).thenReturn(Optional.of(User.builder().id(8L).email("member@example.test").build()));
        when(stops.save(any(ItineraryStop.class))).thenAnswer(i -> i.getArgument(0));
        when(inspirations.save(any(Inspiration.class))).thenAnswer(i -> i.getArgument(0));
        when(trips.save(any(Trip.class))).thenAnswer(i -> i.getArgument(0));
    }
    private static Map<String,Object> source(Object id) {
        Map<String,Object> result = new HashMap<>();
        if (id != null) result.put("sourceInspirationId", id);
        return result;
    }

    @Test void currencySymbolsResolveToTheCorrectBudgetCurrencies() {
        Map<String,String> values = new LinkedHashMap<>();
        values.put("NZ$100", "NZD");values.put("A$100", "AUD");values.put("C$100", "CAD");
        values.put("S$100", "SGD");values.put("Rp100", "IDR");values.put("$100", "USD");
        values.put("€100", "EUR");values.put("£100", "GBP");values.put("¥100", "JPY");
        values.put("฿100", "THB");values.put("  A$150  ", "AUD");values.put("100", "USD");
        for (var pair : values.entrySet()) {
            assertEquals(pair.getValue(), ReflectionTestUtils.invokeMethod(service, "extractCurrency", pair.getKey()));
        }
        assertEquals("USD", ReflectionTestUtils.invokeMethod(service, "extractCurrency", (Object)null));
    }

    @Test void cityRoutingFallsBackOnlyOutsideDefinedLegDayRanges() {
        when(legs.findByTripIdOrderByOrderIndexAsc(5L)).thenReturn(List.of());
        assertEquals("Sydney", ReflectionTestUtils.invokeMethod(service, "getCityForDay", 5L, 2, "Sydney"));
        assertEquals("The trip is based in Sydney.", ReflectionTestUtils.invokeMethod(service, "buildLocationContext", 5L, "Sydney"));
        var a = TripLeg.builder().city("Canberra").startDay(2).endDay(3).build();
        var b = TripLeg.builder().city("Melbourne").startDay(4).endDay(5).build();
        when(legs.findByTripIdOrderByOrderIndexAsc(5L)).thenReturn(List.of(a,b));
        assertEquals("Sydney", ReflectionTestUtils.invokeMethod(service, "getCityForDay", 5L, 1, "Sydney"));
        assertEquals("Canberra", ReflectionTestUtils.invokeMethod(service, "getCityForDay", 5L, 2, "Sydney"));
        assertEquals("Melbourne", ReflectionTestUtils.invokeMethod(service, "getCityForDay", 5L, 5, "Sydney"));
        assertEquals("Sydney", ReflectionTestUtils.invokeMethod(service, "getCityForDay", 5L, 10, "Sydney"));
        String context = ReflectionTestUtils.invokeMethod(service, "buildLocationContext", 5L, "Sydney");
        assertTrue(context.contains("Canberra"));assertTrue(context.contains("Melbourne"));
        assertEquals("Some short text", ReflectionTestUtils.invokeMethod(service, "truncate", "Some short text", 80));
        assertEquals("123", ReflectionTestUtils.invokeMethod(service, "truncate", "1234", 3));
        assertNull(ReflectionTestUtils.invokeMethod(service, "stripEmojis", (Object)null));
        assertEquals("Harbour walk", ReflectionTestUtils.invokeMethod(service, "stripEmojis", "Harbour walk"));
    }

    @Test void reviewedSuggestionBatchRejectsEveryInvalidSourceIdBeforeWriting() {
        fixture();
        assertThrows(IllegalArgumentException.class, () -> service.addStopsBatch(5L, 8L, null));
        assertThrows(IllegalArgumentException.class, () -> service.addStopsBatch(5L, 8L, List.of()));
        assertThrows(IllegalArgumentException.class, () -> service.addStopsBatch(5L, 8L,
                Collections.nCopies(101, source(7L))));
        for (Object value : Arrays.asList(null,"7",0,-1,1.5,Double.NaN,Double.POSITIVE_INFINITY)) {
            assertThrows(IllegalArgumentException.class, () -> service.addStopsBatch(5L, 8L, List.of(source(value))));
        }
        assertThrows(IllegalArgumentException.class, () -> service.addStopsBatch(5L, 8L, List.of(source(7L))));
        verify(stops, never()).save(any());
    }

    @Test void sourceMustBelongToTripAndBePendingOrFailedNotAlreadyArchived() {
        fixture();
        Inspiration source = Inspiration.builder().id(7L).trip(Trip.builder().id(99L).build())
                .processingStatus("PENDING").build();
        when(inspirations.findById(7L)).thenReturn(Optional.of(source));
        assertThrows(IllegalArgumentException.class, () -> service.addStopsBatch(5L, 8L, List.of(source(7L))));
        source.setTrip(trip());source.setProcessingStatus("USED");
        assertThrows(IllegalArgumentException.class, () -> service.addStopsBatch(5L, 8L, List.of(source(7L))));
        source.setProcessingStatus("COMPLETE");
        assertThrows(IllegalArgumentException.class, () -> service.addStopsBatch(5L, 8L, List.of(source(7L))));
        source.setProcessingStatus("FAILED");
        Map<String,Object> valid = source(7L);
        valid.put("name", "Museum");valid.put("time", "09:00");valid.put("duration", 75);
        valid.put("dayNumber", 2);valid.put("estimatedCostPerPerson", 25.0);
        valid.put("latitude", -33.87);valid.put("longitude", 151.20);
        assertEquals(1, service.addStopsBatch(5L, 8L, List.of(valid)).size());
        assertEquals("USED", source.getProcessingStatus());
        verify(stops).save(argThat(s -> "10:15".equals(s.getEndTime()) && s.getDayNumber() == 2));
    }

    @Test void reviewedSuggestionDefaultsAndUnparseableTimeDoNotLoseSource() {
        fixture();
        Inspiration source = Inspiration.builder().id(7L).trip(trip()).processingStatus("PROCESSING").build();
        when(inspirations.findById(7L)).thenReturn(Optional.of(source));
        assertEquals(1, service.addStopsBatch(5L,8L,List.of(source(7L))).size());
        source.setProcessingStatus("FAILED");
        Map<String,Object> badTime = source(7L);
        badTime.put("time", "invalid");badTime.put("duration", 30);
        assertThrows(java.time.format.DateTimeParseException.class,
                () -> service.addStopsBatch(5L,8L,List.of(badTime)));
        verify(stops, times(1)).save(any(ItineraryStop.class));
    }
}
