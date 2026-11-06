package com.example.demo.service;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Covers alternative user-input descriptions and default prompt choices without any remote API calls. */
class GeminiPromptBranchMatrixTest {
    private final OpenAiService openAi = mock(OpenAiService.class);
    private final GeminiService facade = new GeminiService(openAi);

    private void configured() {
        when(openAi.isAvailable()).thenReturn(true);
        when(openAi.generate(anyString(), any(AiResponseFormat.class), anyList())).thenReturn("[]");
    }

    @Test void individualInspirationTypesPreserveOptionalMetadataAndContext() {
        configured();
        String[][] inputs = {
                {"TEXT", "museum", "", ""},
                {"LINK", "https://example.test", "", ""},
                {"LINK", "https://example.test", "notable event", "Named neighbourhood"},
                {"IMAGE", "photo.png", "uploaded image", ""},
                {"IMAGE", "photo.png", "beach and trees", "Named neighbourhood"},
                {"VOICE", "audio.webm", "voice note", ""},
                {"VOICE", "audio.webm", "transcription", "Named neighbourhood"},
                {"PDF", "itinerary.pdf", "", ""},
                {"PDF", "itinerary.pdf", "document notes", "Named neighbourhood"},
                {"OTHER", "file.txt", "file note", ""}
        };
        for (String[] input : inputs) {
            assertEquals("[]", facade.processInspiration(input[0], input[1], input[2], "Sydney", null, "AUD", input[3]));
        }
        verify(openAi, times(inputs.length)).generate(anyString(), eq(AiResponseFormat.INSPIRATIONS), anyList());
        verify(openAi, times(2)).generate(anyString(), eq(AiResponseFormat.INSPIRATIONS), eq(List.of("photo.png")));
    }

    @Test void batchHandlesAllUploadTypesAndMissingOrPresentNotes() {
        configured();
        List<Map<String,String>> batch = List.of(
                Map.of("content", "street food"),
                Map.of("type", "LINK", "content", "https://example.test"),
                Map.of("type", "LINK", "content", "https://example.test", "metadata", "Tour"),
                Map.of("type", "IMAGE", "content", "imageA", "metadata", "uploaded image"),
                Map.of("type", "IMAGE", "content", "imageB", "metadata", "Harbour"),
                Map.of("type", "VOICE", "content", "audio", "metadata", "voice note"),
                Map.of("type", "VOICE", "content", "audio", "metadata", "Listen here"),
                Map.of("type", "PDF", "content", ""),
                Map.of("type", "PDF", "content", "brochure", "metadata", "Accessible"),
                Map.of("type", "TXT", "content", "notes"),
                Map.of("type", "TXT", "content", "more notes", "metadata", "Original")
        );
        assertEquals("[]", facade.processMultipleInspirations(batch, "Sydney", null, "AUD", null));
        verify(openAi).generate(anyString(), eq(AiResponseFormat.MULTI_INSPIRATIONS), eq(List.of("imageA", "imageB")));
        assertEquals("[]", facade.processMultipleInspirations(List.of(Map.of("type", "TEXT", "content", "Museum")),
                "Sydney", "November", "AUD", "Walking zone"));
    }

    @Test void allPromptDefaultOptionsAreHandledWithExplicitAndMissingPreferences() {
        configured();
        facade.generateItinerary("Sydney", "Dates", "Budget", 2, List.of(), null, null, 2);
        facade.generateItinerary("Sydney", "Dates", "Budget", 2, List.of("Museum"), "CBD", "AUD", 2);
        facade.generateItineraryAroundExisting("Sydney", "Dates", "Budget", 2, List.of(), "Fixed plans", null, null, 2);
        facade.generateItineraryAroundExisting("Sydney", "Dates", "Budget", 2, List.of("Museum"), "Fixed plans", "CBD", "AUD", 2);
        facade.fillDayGaps("Sydney", 1, "Already booked", null, null, null, null);
        facade.fillDayGaps("Sydney", 1, "Already booked", "", "", "", "");
        facade.fillDayGaps("Sydney", 1, "Already booked", "Lunch", "AUD", "CBD", "Other day");
        facade.suggestReplacement("Sydney", 1, "Beach", null, "Other plans", null, null);
        facade.suggestReplacement("Sydney", 1, "Beach", "", "Other plans", "", "");
        facade.suggestReplacement("Sydney", 1, "Beach", "Indoor activity", "Other plans", "Rejected museum", "AUD");
        facade.generateTravelTips("Sydney", null);
        facade.generateTravelTips("Sydney", "");
        facade.generateTravelTips("Sydney", "Australia");
        verify(openAi, times(13)).generate(anyString(), any(AiResponseFormat.class), eq(List.of()));
    }

    @Test void providerAvailabilityChecksDistinguishBlankKeysAndActiveOverrides() {
        assertFalse(facade.isOpenAiAvailable());
        ReflectionTestUtils.setField(facade, "geminiApiKey", "  ");
        ReflectionTestUtils.setField(facade, "groqApiKey", "");
        assertFalse(facade.isGeminiAvailable());
        assertFalse(facade.isGroqAvailable());
        ReflectionTestUtils.setField(facade, "geminiApiKey", "test-only-key");
        ReflectionTestUtils.setField(facade, "groqApiKey", "test-only-key");
        assertTrue(facade.isGeminiAvailable());
        assertTrue(facade.isGroqAvailable());
        facade.setProvider("gemini");
        assertTrue(facade.isAvailable());
        assertEquals("gemini-3.6-flash", facade.getModel());
        assertThrows(AiServiceException.class, () -> facade.processInspiration("IMAGE", "photo.png", "", "Sydney", "Dates", "AUD", null));
        facade.setProvider("groq");
        assertTrue(facade.isAvailable());
        assertEquals("openai/gpt-oss-120b", facade.getModel());
        assertThrows(AiServiceException.class, () -> facade.processInspiration("IMAGE", "photo.png", "", "Sydney", "Dates", "AUD", null));
    }
}
