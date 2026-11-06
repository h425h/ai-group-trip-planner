package com.example.demo.service;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Offline checks of provider selection, prompt construction and delegation. No remote AI calls. */
class GeminiFacadeExtendedTest {
    private final OpenAiService openai = mock(OpenAiService.class);
    private final GeminiService service = new GeminiService(openai);

    private void mockAvailable() {
        when(openai.isAvailable()).thenReturn(true);
        when(openai.generate(anyString(), any(AiResponseFormat.class), anyList())).thenReturn("[]");
    }
    private String capturedPrompt() {
        ArgumentCaptor<String> prompt = ArgumentCaptor.forClass(String.class);
        verify(openai, atLeastOnce()).generate(prompt.capture(), any(AiResponseFormat.class), anyList());
        return prompt.getValue();
    }
    @Test void providerDefaultsToOpenAiAndRejectsUnknownValues() {
        when(openai.getModel()).thenReturn("gpt-6-sol");
        assertEquals("openai", service.getProvider());
        assertEquals("gpt-6-sol", service.getModel());
        assertThrows(IllegalArgumentException.class, () -> service.setProvider("unknown"));
        service.setProvider("groq");
        assertEquals("openai/gpt-oss-120b", service.getModel());
        assertFalse(service.isAvailable());
        service.setProvider("gemini");
        assertEquals("gemini-3.6-flash", service.getModel());
        assertFalse(service.isGeminiAvailable());
        assertFalse(service.isGroqAvailable());
    }
    @Test void missingKeyPreventsGenerationRatherThanReportingSuccess() {
        assertThrows(AiServiceException.class, () -> service.generateTravelTips("Sydney", "Australia"));
        verify(openai, never()).generate(anyString(), any(), anyList());
    }
    @Test void textInspirationPreservesDestinationContext() {
        mockAvailable();
        assertEquals("[]", service.processInspiration("TEXT", "Opera House", null, "Sydney", "November", "AUD", "In Australia"));
        String prompt = capturedPrompt();
        assertTrue(prompt.contains("Opera House"));
        assertTrue(prompt.contains("In Australia"));
        verify(openai).generate(anyString(), eq(AiResponseFormat.INSPIRATIONS), eq(List.of()));
    }
    @Test void uploadedImageUsesImageInputs() {
        mockAvailable();
        assertEquals("[]", service.processInspiration("IMAGE", "data:image/png;base64,AA", "A sunny beach", "Sydney", "November", "AUD", null));
        verify(openai).generate(anyString(), eq(AiResponseFormat.INSPIRATIONS), eq(List.of("data:image/png;base64,AA")));
        assertTrue(capturedPrompt().contains("A sunny beach"));
    }
    @Test void linkAndVoiceInspirationsIncludeUserExplanations() {
        mockAvailable();
        service.processInspiration("LINK", "https://example.org", "Art exhibit", "Sydney", "November", "AUD", null);
        service.processInspiration("VOICE", "", "Visit the harbour", "Sydney", "November", "AUD", null);
        ArgumentCaptor<String> prompts = ArgumentCaptor.forClass(String.class);
        verify(openai, times(2)).generate(prompts.capture(), eq(AiResponseFormat.INSPIRATIONS), anyList());
        assertTrue(prompts.getAllValues().get(0).contains("Art exhibit"));
        assertTrue(prompts.getAllValues().get(1).contains("Visit the harbour"));
    }
    @Test void batchIncludesProvenanceAndImageInputs() {
        mockAvailable();
        assertEquals("[]", service.processMultipleInspirations(List.of(
                Map.of("type", "TEXT", "content", "Museum"),
                Map.of("type", "IMAGE", "content", "photo-1", "metadata", "A waterfall")
        ), "Kyoto", "December", "JPY", null));
        verify(openai).generate(anyString(), eq(AiResponseFormat.MULTI_INSPIRATIONS), eq(List.of("photo-1")));
        assertTrue(capturedPrompt().contains("Museum"));
    }
    @Test void emptyBatchAvoidsRemoteCall() {
        when(openai.isAvailable()).thenReturn(true);
        assertEquals("[]", service.processMultipleInspirations(List.of(), "Kyoto", "December", "JPY", null));
        verify(openai, never()).generate(anyString(), any(), anyList());
    }
    @Test void quickActionsRejectInvalidKindAndSupportThreeValidKinds() {
        assertThrows(IllegalArgumentException.class, () -> service.suggestDayQuickAction("Tokyo", 1, "AUD", "invalid", "[]"));
        mockAvailable();
        for (String action : List.of("walking", "cheaper", "surprise")) {
            assertEquals("[]", service.suggestDayQuickAction("Tokyo", 1, "AUD", action, "[]"));
        }
        verify(openai, times(3)).generate(anyString(), eq(AiResponseFormat.DAY_QUICK_ACTIONS), eq(List.of()));
    }
    @Test void itineraryGenerationDelegatesWithDayBoundaries() {
        mockAvailable();
        assertEquals("[]", service.generateItinerary("Sydney", "Nov 10-12", "500 AUD", 3, List.of("Art museum"), "Sydney CBD", "AUD", 3));
        assertTrue(capturedPrompt().contains("Art museum"));
        verify(openai).generate(anyString(), eq(AiResponseFormat.ITINERARY), eq(List.of()));
    }
    @Test void gapFillingUsesExistingItemsAndAvoidsDuplicates() {
        mockAvailable();
        service.generateItineraryAroundExisting("Sydney", "November", "$1000", 2, List.of("Harbour"), "Already booked", null, "AUD", 2);
        service.fillDayGaps("Sydney", 2, "Museum", "Food", "AUD", null, "Opera House");
        verify(openai).generate(anyString(), eq(AiResponseFormat.ITINERARY), eq(List.of()));
        verify(openai).generate(anyString(), eq(AiResponseFormat.DAY_ACTIVITIES), eq(List.of()));
    }
    @Test void rejectedReplacementIsIncludedAsAvoidanceConstraint() {
        mockAvailable();
        service.suggestReplacement("Sydney", 2, "Beach walk", "Indoors", "Museum", "Old suggestion", "AUD");
        assertTrue(capturedPrompt().contains("Old suggestion"));
        verify(openai).generate(anyString(), eq(AiResponseFormat.REPLACEMENT), eq(List.of()));
    }
    @Test void travelTipsPromptIncludesDestinationCountry() {
        mockAvailable();
        service.generateTravelTips("Tokyo", "Japan");
        assertTrue(capturedPrompt().contains("Tokyo, Japan"));
        verify(openai).generate(anyString(), eq(AiResponseFormat.TRAVEL_TIPS), eq(List.of()));
    }
}
