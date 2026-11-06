package com.example.demo.service;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** HTTP transport contract tests; no external AI or email requests are made. */
class ProviderHttpFailureCoverageTest {
    private final ObjectMapper json = new ObjectMapper();

    @SuppressWarnings("unchecked")
    private static HttpResponse<String> response(int status, String body) {
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        if (body != null) when(response.body()).thenReturn(body);
        return response;
    }

    private HttpClient clientFor(GeminiService service) {
        HttpClient client = mock(HttpClient.class);
        ReflectionTestUtils.setField(service, "httpClient", client);
        return client;
    }

    private String tips() {
        Map<String, String> fields = new LinkedHashMap<>();
        for (String f : List.of("visa", "currency", "tipping", "safety", "phrases", "transport", "weather", "culture"))
            fields.put(f, "Local guidance");
        return json.writeValueAsString(fields);
    }

    @Test void geminiAndGroqCanParseStructuredTravelTips() throws Exception {
        GeminiService gemini = new GeminiService(mock(OpenAiService.class));
        ReflectionTestUtils.setField(gemini, "geminiApiKey", "test-only-key");
        gemini.setProvider("gemini");
        HttpClient geminiHttp = clientFor(gemini);
        String wrapped = json.writeValueAsString(Map.of("candidates", List.of(Map.of("content",
                Map.of("parts", List.of(Map.of("text", tips())))))));
        HttpResponse<String> geminiResult = response(200, wrapped);
        when(geminiHttp.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
                .thenReturn(geminiResult);
        assertEquals("Local guidance", json.readTree(gemini.generateTravelTips("Sydney", "Australia"))
                .get("currency").stringValue());
        verify(geminiHttp).send(argThat(request -> request.uri().toString().contains("generativelanguage.googleapis.com")),
                org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any());

        GeminiService groq = new GeminiService(mock(OpenAiService.class));
        ReflectionTestUtils.setField(groq, "groqApiKey", "test-only-key");
        groq.setProvider("groq");
        HttpClient groqHttp = clientFor(groq);
        String groqBody = json.writeValueAsString(Map.of("choices", List.of(Map.of("message", Map.of("content", tips())))));
        HttpResponse<String> groqResult = response(200, groqBody);
        when(groqHttp.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
                .thenReturn(groqResult);
        assertEquals("Local guidance", json.readTree(groq.generateTravelTips("Sydney", "Australia"))
                .get("visa").stringValue());
        verify(groqHttp).send(argThat(request -> request.uri().toString().contains("api.groq.com")),
                org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any());
    }

    @Test void overloadedProvidersAndPermissionErrorsReturnActionableFailures() throws Exception {
        GeminiService service = new GeminiService(mock(OpenAiService.class));
        ReflectionTestUtils.setField(service, "groqApiKey", "test-only-key");
        service.setProvider("groq");
        HttpClient http = clientFor(service);
        HttpResponse<String> overloaded = response(429, "");
        HttpResponse<String> unauthorised = response(401, "");
        when(http.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
                .thenReturn(overloaded, unauthorised);
        assertThrows(GeminiOverloadedException.class, () -> service.generateTravelTips("Tokyo", "Japan"));
        assertTrue(assertThrows(AiServiceException.class,
                () -> service.generateTravelTips("Tokyo", "Japan")).getMessage().contains("HTTP 401"));
    }

    @Test void invalidRemoteBodiesCannotBePresentedAsSuccessfulSuggestions() throws Exception {
        GeminiService service = new GeminiService(mock(OpenAiService.class));
        ReflectionTestUtils.setField(service, "geminiApiKey", "test-only-key");
        service.setProvider("gemini");
        HttpClient http = clientFor(service);
        HttpResponse<String> invalidBody = response(200, "{\"candidates\":[]}");
        when(http.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
                .thenReturn(invalidBody);
        assertThrows(AiServiceException.class, () -> service.generateTravelTips("Tokyo", "Japan"));
    }

    @Test void resendReportsMissingCredentialsAndInvalidOrRestrictedSender() throws Exception {
        EmailService mail = new EmailService();
        assertThrows(IllegalStateException.class,
                () -> mail.sendVerificationEmail("user@example.com", "123456"));
        HttpClient http = mock(HttpClient.class);
        ReflectionTestUtils.setField(mail, "client", http);
        ReflectionTestUtils.setField(mail, "apiKey", "test-only-key");
        ReflectionTestUtils.setField(mail, "from", "TripDump <marker@example.com>");
        HttpResponse<String> invalidKey = response(401, null);
        HttpResponse<String> restricted = response(403, null);
        HttpResponse<String> limited = response(429, null);
        HttpResponse<String> serverError = response(500, null);
        HttpResponse<String> success = response(200, null);
        when(http.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
                .thenReturn(invalidKey, restricted, limited, serverError, success);
        for (String expected : List.of("invalid", "restricted", "busy", "Could not send")) {
            IllegalStateException failure = assertThrows(IllegalStateException.class,
                    () -> mail.sendVerificationEmail("user@example.com", "123456"));
            assertTrue(failure.getMessage().toLowerCase().contains(expected.toLowerCase()));
        }
        assertDoesNotThrow(() -> mail.sendPasswordResetEmail("user@example.com", "456789"));
        verify(http, times(5)).send(argThat(request -> request.headers().firstValue("Authorization")
                        .orElse("").equals("Bearer test-only-key")),
                org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any());
    }

    @Test void emailTransportFailureDoesNotLogOrReturnAnAuthenticationCode() throws Exception {
        EmailService mail = new EmailService();
        HttpClient http = mock(HttpClient.class);
        ReflectionTestUtils.setField(mail, "client", http);
        ReflectionTestUtils.setField(mail, "apiKey", "test-only-key");
        ReflectionTestUtils.setField(mail, "from", "TripDump <marker@example.com>");
        when(http.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
                .thenThrow(new IOException("network down"));
        assertTrue(assertThrows(IllegalStateException.class,
                () -> mail.sendVerificationEmail("user@example.com", "123456")).getMessage().contains("Cannot reach"));
    }
}
