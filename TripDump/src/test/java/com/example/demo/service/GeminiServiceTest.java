package com.example.demo.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class GeminiServiceTest {

    private GeminiService geminiService;
    private HttpClient httpClient;

    private static final String GEMINI_OK =
            "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"[{\\\"name\\\":\\\"Senso-ji Temple\\\",\\\"note\\\":\\\"Historic temple\\\",\\\"category\\\":\\\"ACTIVITY\\\",\\\"confidence\\\":\\\"HIGH\\\"}]\"}]}}]}";

    private static final String GROQ_OK =
            "{\"choices\":[{\"message\":{\"content\":\"[{\\\"name\\\":\\\"Senso-ji Temple\\\"}]\"}}]}";

    private static final String TIPS_JSON =
            "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"{\\\"visa\\\":\\\"No visa needed\\\",\\\"currency\\\":\\\"JPY\\\"}\"}]}}]}";

    private static final String TIPS_MARKDOWN =
            "{\"candidates\":[{\"content\":{\"parts\":[{\"text\":\"```json\\n{\\\"visa\\\":\\\"No visa needed\\\"}\\n```\"}]}}]}";

    @BeforeEach
    void setUp() {
        geminiService = new GeminiService();
        httpClient = mock(HttpClient.class);
        ReflectionTestUtils.setField(geminiService, "httpClient", httpClient);
        ReflectionTestUtils.setField(geminiService, "geminiApiKey", "test-key");
        ReflectionTestUtils.setField(geminiService, "groqApiKey", "test-groq-key");
        ReflectionTestUtils.setField(geminiService, "defaultProvider", "gemini");
    }

    @SuppressWarnings("unchecked")
    private void mockHttp(int status, String body) throws Exception {
        HttpResponse<String> resp = mock(HttpResponse.class);
        when(resp.statusCode()).thenReturn(status);
        when(resp.body()).thenReturn(body);
        when(httpClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(resp);
    }

    // --- isAvailable / getProvider / setProvider ---

    @Test
    void isAvailable_geminiWithKey_returnsTrue() {
        assertTrue(geminiService.isAvailable());
    }

    @Test
    void isAvailable_geminiBlankKey_returnsFalse() {
        ReflectionTestUtils.setField(geminiService, "geminiApiKey", "");
        assertFalse(geminiService.isAvailable());
    }

    @Test
    void isAvailable_geminiNullKey_returnsFalse() {
        ReflectionTestUtils.setField(geminiService, "geminiApiKey", null);
        assertFalse(geminiService.isAvailable());
    }

    @Test
    void isAvailable_groqWithKey_returnsTrue() {
        geminiService.setProvider("groq");
        assertTrue(geminiService.isAvailable());
    }

    @Test
    void isAvailable_groqBlankKey_returnsFalse() {
        geminiService.setProvider("groq");
        ReflectionTestUtils.setField(geminiService, "groqApiKey", "");
        assertFalse(geminiService.isAvailable());
    }

    @Test
    void isAvailable_groqNullKey_returnsFalse() {
        geminiService.setProvider("groq");
        ReflectionTestUtils.setField(geminiService, "groqApiKey", null);
        assertFalse(geminiService.isAvailable());
    }

    @Test
    void getProvider_defaultIsGemini() {
        assertEquals("gemini", geminiService.getProvider());
    }

    @Test
    void getProvider_afterOverride_returnsOverride() {
        geminiService.setProvider("groq");
        assertEquals("groq", geminiService.getProvider());
    }

    @Test
    void setProvider_invalidProvider_throws() {
        assertThrows(IllegalArgumentException.class, () -> geminiService.setProvider("openai"));
    }

    @Test
    void isGeminiAvailable_withKey_returnsTrue() {
        assertTrue(geminiService.isGeminiAvailable());
    }

    @Test
    void isGeminiAvailable_blankKey_returnsFalse() {
        ReflectionTestUtils.setField(geminiService, "geminiApiKey", "");
        assertFalse(geminiService.isGeminiAvailable());
    }

    @Test
    void isGroqAvailable_withKey_returnsTrue() {
        assertTrue(geminiService.isGroqAvailable());
    }

    @Test
    void isGroqAvailable_blankKey_returnsFalse() {
        ReflectionTestUtils.setField(geminiService, "groqApiKey", "");
        assertFalse(geminiService.isGroqAvailable());
    }

    // --- processInspiration ---

    @Test
    void processInspiration_notAvailable_returnsNull() {
        ReflectionTestUtils.setField(geminiService, "geminiApiKey", "");
        assertNull(geminiService.processInspiration("TEXT", "sushi", null, "Tokyo", null, "USD", null));
    }

    @Test
    void processInspiration_textType_success() throws Exception {
        mockHttp(200, GEMINI_OK);
        String result = geminiService.processInspiration("TEXT", "I want sushi", null,
                "Tokyo", "2024-01-01 to 2024-01-05", "USD", null);
        assertNotNull(result);
        assertTrue(result.contains("Senso-ji Temple"));
    }

    @Test
    void processInspiration_linkType_withMetadata() throws Exception {
        mockHttp(200, GEMINI_OK);
        String result = geminiService.processInspiration("LINK", "https://example.com",
                "Great food spots", "Tokyo", null, "JPY",
                "Multi-city: Tokyo (days 1-3), Osaka (days 4-5)");
        assertNotNull(result);
    }

    @Test
    void processInspiration_linkType_nullMetadata() throws Exception {
        mockHttp(200, GEMINI_OK);
        String result = geminiService.processInspiration("LINK", "https://example.com",
                null, "Tokyo", null, "JPY", null);
        assertNotNull(result);
    }

    @Test
    void processInspiration_imageType_withCaption() throws Exception {
        mockHttp(200, GEMINI_OK);
        String result = geminiService.processInspiration("IMAGE", "photo.jpg",
                "Beautiful shrine", "Kyoto", null, "JPY", null);
        assertNotNull(result);
    }

    @Test
    void processInspiration_imageType_defaultCaption() throws Exception {
        mockHttp(200, GEMINI_OK);
        String result = geminiService.processInspiration("IMAGE", "photo.jpg",
                "uploaded image", "Kyoto", null, "JPY", null);
        assertNotNull(result);
    }

    @Test
    void processInspiration_voiceType_withTranscript() throws Exception {
        mockHttp(200, GEMINI_OK);
        String result = geminiService.processInspiration("VOICE", "audio.mp3",
                "Visit temples", "Tokyo", null, "JPY", null);
        assertNotNull(result);
    }

    @Test
    void processInspiration_voiceType_defaultNote() throws Exception {
        mockHttp(200, GEMINI_OK);
        String result = geminiService.processInspiration("VOICE", "audio.mp3",
                "voice note", "Tokyo", null, "JPY", null);
        assertNotNull(result);
    }

    @Test
    void processInspiration_unknownType_usesDefault() throws Exception {
        mockHttp(200, GEMINI_OK);
        String result = geminiService.processInspiration("VIDEO", "video.mp4",
                "Travel vlog", "Tokyo", null, "USD", null);
        assertNotNull(result);
    }

    @Test
    void processInspiration_unknownType_nullMetadata() throws Exception {
        mockHttp(200, GEMINI_OK);
        String result = geminiService.processInspiration("VIDEO", "video.mp4",
                null, "Tokyo", null, "USD", null);
        assertNotNull(result);
    }

    @Test
    void processInspiration_gemini503_throwsOverloaded() throws Exception {
        mockHttp(503, "overloaded");
        assertThrows(GeminiOverloadedException.class, () ->
                geminiService.processInspiration("TEXT", "test", null, "Tokyo", null, "USD", null));
    }

    @Test
    void processInspiration_geminiNon200_returnsNull() throws Exception {
        mockHttp(400, "bad request");
        assertNull(geminiService.processInspiration("TEXT", "test", null, "Tokyo", null, "USD", null));
    }

    @Test
    void processInspiration_ioException_returnsNull() throws Exception {
        when(httpClient.send(any(), any())).thenThrow(new IOException("connection refused"));
        assertNull(geminiService.processInspiration("TEXT", "test", null, "Tokyo", null, "USD", null));
    }

    @Test
    void processInspiration_timeout_returnsNull() throws Exception {
        when(httpClient.send(any(), any())).thenThrow(new java.net.http.HttpTimeoutException("timeout"));
        assertNull(geminiService.processInspiration("TEXT", "test", null, "Tokyo", null, "USD", null));
    }

    @Test
    void processInspiration_malformedJson_returnsNull() throws Exception {
        mockHttp(200, "not valid json");
        assertNull(geminiService.processInspiration("TEXT", "test", null, "Tokyo", null, "USD", null));
    }

    // --- Groq provider path ---

    @Test
    void processInspiration_groqProvider_success() throws Exception {
        geminiService.setProvider("groq");
        mockHttp(200, GROQ_OK);
        String result = geminiService.processInspiration("TEXT", "I want sushi", null,
                "Tokyo", null, "USD", null);
        assertNotNull(result);
        assertTrue(result.contains("Senso-ji Temple"));
    }

    @Test
    void processInspiration_groq429_throwsOverloaded() throws Exception {
        geminiService.setProvider("groq");
        mockHttp(429, "rate limited");
        assertThrows(GeminiOverloadedException.class, () ->
                geminiService.processInspiration("TEXT", "test", null, "Tokyo", null, "USD", null));
    }

    @Test
    void processInspiration_groq503_throwsOverloaded() throws Exception {
        geminiService.setProvider("groq");
        mockHttp(503, "overloaded");
        assertThrows(GeminiOverloadedException.class, () ->
                geminiService.processInspiration("TEXT", "test", null, "Tokyo", null, "USD", null));
    }

    @Test
    void processInspiration_groqNon200_returnsNull() throws Exception {
        geminiService.setProvider("groq");
        mockHttp(500, "server error");
        assertNull(geminiService.processInspiration("TEXT", "test", null, "Tokyo", null, "USD", null));
    }

    @Test
    void processInspiration_groqMalformedJson_returnsNull() throws Exception {
        geminiService.setProvider("groq");
        mockHttp(200, "broken");
        assertNull(geminiService.processInspiration("TEXT", "test", null, "Tokyo", null, "USD", null));
    }

    // --- processMultipleInspirations ---

    @Test
    void processMultipleInspirations_notAvailable_returnsNull() {
        ReflectionTestUtils.setField(geminiService, "geminiApiKey", "");
        assertNull(geminiService.processMultipleInspirations(
                List.of(Map.of("type", "TEXT", "content", "sushi")),
                "Tokyo", null, "USD", null));
    }

    @Test
    void processMultipleInspirations_emptyList_returnsNull() {
        assertNull(geminiService.processMultipleInspirations(List.of(), "Tokyo", null, "USD", null));
    }

    @Test
    void processMultipleInspirations_textItems_success() throws Exception {
        mockHttp(200, GEMINI_OK);
        String result = geminiService.processMultipleInspirations(
                List.of(Map.of("type", "TEXT", "content", "sushi"),
                        Map.of("type", "TEXT", "content", "temples")),
                "Tokyo", "2024-01-01", "USD", null);
        assertNotNull(result);
    }

    @Test
    void processMultipleInspirations_mixedTypes() throws Exception {
        mockHttp(200, GEMINI_OK);
        String result = geminiService.processMultipleInspirations(
                List.of(Map.of("type", "TEXT", "content", "sushi"),
                        Map.of("type", "LINK", "content", "https://example.com", "metadata", "food guide"),
                        Map.of("type", "IMAGE", "content", "photo.jpg", "metadata", "shrine photo"),
                        Map.of("type", "IMAGE", "content", "photo2.jpg", "metadata", "uploaded image"),
                        Map.of("type", "VOICE", "content", "audio.mp3", "metadata", "visit parks"),
                        Map.of("type", "VOICE", "content", "audio2.mp3", "metadata", "voice note"),
                        Map.of("type", "PDF", "content", "itinerary text", "metadata", "Travel guide PDF"),
                        Map.of("type", "VIDEO", "content", "video.mp4", "metadata", "travel vlog")),
                "Tokyo", null, "JPY", "Multi-city: Tokyo days 1-3");
        assertNotNull(result);
    }

    @Test
    void processMultipleInspirations_pdfWithContent() throws Exception {
        mockHttp(200, GEMINI_OK);
        String result = geminiService.processMultipleInspirations(
                List.of(Map.of("type", "PDF", "content", "Extracted text from the PDF document", "metadata", "Travel guide")),
                "Tokyo", null, "USD", null);
        assertNotNull(result);
    }

    @Test
    void processMultipleInspirations_overloaded_throws() throws Exception {
        mockHttp(503, "overloaded");
        assertThrows(GeminiOverloadedException.class, () ->
                geminiService.processMultipleInspirations(
                        List.of(Map.of("type", "TEXT", "content", "test")),
                        "Tokyo", null, "USD", null));
    }

    @Test
    void processMultipleInspirations_exception_returnsNull() throws Exception {
        when(httpClient.send(any(), any())).thenThrow(new IOException("fail"));
        assertNull(geminiService.processMultipleInspirations(
                List.of(Map.of("type", "TEXT", "content", "test")),
                "Tokyo", null, "USD", null));
    }

    // --- generateItinerary ---

    @Test
    void generateItinerary_notAvailable_returnsNull() {
        ReflectionTestUtils.setField(geminiService, "geminiApiKey", "");
        assertNull(geminiService.generateItinerary("Tokyo", "Jan 1-5", "$2000", 2,
                List.of("sushi"), null, "USD", 5));
    }

    @Test
    void generateItinerary_success() throws Exception {
        mockHttp(200, GEMINI_OK);
        String result = geminiService.generateItinerary("Tokyo", "Jan 1-5", "$2000", 2,
                List.of("sushi", "temples"), "Multi-city context", "JPY", 5);
        assertNotNull(result);
    }

    @Test
    void generateItinerary_emptyInspirations() throws Exception {
        mockHttp(200, GEMINI_OK);
        String result = geminiService.generateItinerary("Tokyo", "Jan 1-5", "$2000", 2,
                List.of(), null, null, 5);
        assertNotNull(result);
    }

    @Test
    void generateItinerary_nullCurrency_defaultsToUSD() throws Exception {
        mockHttp(200, GEMINI_OK);
        String result = geminiService.generateItinerary("Tokyo", "Jan 1-5", "$2000", 2,
                List.of(), null, "", 3);
        assertNotNull(result);
    }

    @Test
    void generateItinerary_overloaded_throws() throws Exception {
        mockHttp(503, "overloaded");
        assertThrows(GeminiOverloadedException.class, () ->
                geminiService.generateItinerary("Tokyo", "Jan 1-5", "$2000", 2,
                        List.of("sushi"), null, "USD", 5));
    }

    @Test
    void generateItinerary_exception_returnsNull() throws Exception {
        when(httpClient.send(any(), any())).thenThrow(new IOException("fail"));
        assertNull(geminiService.generateItinerary("Tokyo", "Jan 1-5", "$2000", 2,
                List.of("sushi"), null, "USD", 5));
    }

    // --- generateItineraryAroundExisting ---

    @Test
    void generateItineraryAroundExisting_notAvailable_returnsNull() {
        ReflectionTestUtils.setField(geminiService, "geminiApiKey", "");
        assertNull(geminiService.generateItineraryAroundExisting("Tokyo", "Jan 1-5", "$2000", 2,
                List.of("sushi"), "Day 1: temple at 09:00", null, "USD", 5));
    }

    @Test
    void generateItineraryAroundExisting_success() throws Exception {
        mockHttp(200, GEMINI_OK);
        String result = geminiService.generateItineraryAroundExisting("Tokyo", "Jan 1-5", "$2000", 2,
                List.of("sushi"), "Day 1: temple at 09:00", "Multi-city", "JPY", 5);
        assertNotNull(result);
    }

    @Test
    void generateItineraryAroundExisting_emptyInspirations_nullCurrency() throws Exception {
        mockHttp(200, GEMINI_OK);
        String result = geminiService.generateItineraryAroundExisting("Tokyo", "Jan 1-5", "$2000", 2,
                List.of(), "Day 1: temple", null, null, 3);
        assertNotNull(result);
    }

    @Test
    void generateItineraryAroundExisting_overloaded() throws Exception {
        mockHttp(503, "overloaded");
        assertThrows(GeminiOverloadedException.class, () ->
                geminiService.generateItineraryAroundExisting("Tokyo", "Jan 1-5", "$2000", 2,
                        List.of(), "existing", null, "USD", 5));
    }

    // --- fillDayGaps ---

    @Test
    void fillDayGaps_notAvailable_returnsNull() {
        ReflectionTestUtils.setField(geminiService, "geminiApiKey", "");
        assertNull(geminiService.fillDayGaps("Tokyo", 1, "09:00 Temple", null, "USD", null, null));
    }

    @Test
    void fillDayGaps_success() throws Exception {
        mockHttp(200, GEMINI_OK);
        String result = geminiService.fillDayGaps("Tokyo", 1, "09:00 Temple",
                "food-focused day", "JPY", "Multi-city", "Day 2: Museum");
        assertNotNull(result);
    }

    @Test
    void fillDayGaps_nullHint_nullContext_nullCurrency() throws Exception {
        mockHttp(200, GEMINI_OK);
        String result = geminiService.fillDayGaps("Tokyo", 1, "09:00 Temple",
                null, null, null, null);
        assertNotNull(result);
    }

    @Test
    void fillDayGaps_blankHint() throws Exception {
        mockHttp(200, GEMINI_OK);
        String result = geminiService.fillDayGaps("Tokyo", 1, "09:00 Temple",
                "", "USD", "", "");
        assertNotNull(result);
    }

    @Test
    void fillDayGaps_overloaded() throws Exception {
        mockHttp(503, "overloaded");
        assertThrows(GeminiOverloadedException.class, () ->
                geminiService.fillDayGaps("Tokyo", 1, "09:00 Temple", null, "USD", null, null));
    }

    @Test
    void fillDayGaps_exception_returnsNull() throws Exception {
        when(httpClient.send(any(), any())).thenThrow(new IOException("fail"));
        assertNull(geminiService.fillDayGaps("Tokyo", 1, "09:00 Temple", null, "USD", null, null));
    }

    // --- suggestReplacement ---

    @Test
    void suggestReplacement_notAvailable_returnsNull() {
        ReflectionTestUtils.setField(geminiService, "geminiApiKey", "");
        assertNull(geminiService.suggestReplacement("Tokyo", 1, "Temple visit", null, "existing", null, "USD"));
    }

    @Test
    void suggestReplacement_success() throws Exception {
        mockHttp(200, GEMINI_OK);
        String result = geminiService.suggestReplacement("Tokyo", 1, "Temple visit",
                "something outdoors", "Museum at 14:00", "Old suggestion", "JPY");
        assertNotNull(result);
    }

    @Test
    void suggestReplacement_nullHint_nullRejected_nullCurrency() throws Exception {
        mockHttp(200, GEMINI_OK);
        String result = geminiService.suggestReplacement("Tokyo", 1, "Temple visit",
                null, "existing", null, null);
        assertNotNull(result);
    }

    @Test
    void suggestReplacement_blankHint_blankRejected() throws Exception {
        mockHttp(200, GEMINI_OK);
        String result = geminiService.suggestReplacement("Tokyo", 1, "Temple visit",
                "", "existing", "", "");
        assertNotNull(result);
    }

    @Test
    void suggestReplacement_overloaded() throws Exception {
        mockHttp(503, "overloaded");
        assertThrows(GeminiOverloadedException.class, () ->
                geminiService.suggestReplacement("Tokyo", 1, "Temple visit", null, "existing", null, "USD"));
    }

    // --- generateTravelTips ---

    @Test
    void generateTravelTips_notAvailable_returnsNull() {
        ReflectionTestUtils.setField(geminiService, "geminiApiKey", "");
        assertNull(geminiService.generateTravelTips("Tokyo", "Japan"));
    }

    @Test
    void generateTravelTips_success() throws Exception {
        mockHttp(200, TIPS_JSON);
        String result = geminiService.generateTravelTips("Tokyo", "Japan");
        assertNotNull(result);
        assertTrue(result.contains("No visa needed"));
    }

    @Test
    void generateTravelTips_stripsMarkdownFences() throws Exception {
        mockHttp(200, TIPS_MARKDOWN);
        String result = geminiService.generateTravelTips("Tokyo", "Japan");
        assertNotNull(result);
        assertFalse(result.contains("```"));
        assertTrue(result.contains("No visa needed"));
    }

    @Test
    void generateTravelTips_nullCountry() throws Exception {
        mockHttp(200, TIPS_JSON);
        String result = geminiService.generateTravelTips("Tokyo", null);
        assertNotNull(result);
    }

    @Test
    void generateTravelTips_blankCountry() throws Exception {
        mockHttp(200, TIPS_JSON);
        String result = geminiService.generateTravelTips("Tokyo", "");
        assertNotNull(result);
    }

    @Test
    void generateTravelTips_overloaded() throws Exception {
        mockHttp(503, "overloaded");
        assertThrows(GeminiOverloadedException.class, () ->
                geminiService.generateTravelTips("Tokyo", "Japan"));
    }

    @Test
    void generateTravelTips_exception_returnsNull() throws Exception {
        when(httpClient.send(any(), any())).thenThrow(new IOException("fail"));
        assertNull(geminiService.generateTravelTips("Tokyo", "Japan"));
    }
}
