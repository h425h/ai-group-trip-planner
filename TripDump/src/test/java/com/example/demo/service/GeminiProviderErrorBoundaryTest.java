package com.example.demo.service;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import java.io.IOException;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Provider failure matrix: no network calls; failures must never masquerade as valid suggestions. */
class GeminiProviderErrorBoundaryTest {
    @SuppressWarnings("unchecked")
    private HttpResponse<String> response(int status, String body) {
        HttpResponse<String> r = mock(HttpResponse.class);
        when(r.statusCode()).thenReturn(status);
        when(r.body()).thenReturn(body);
        return r;
    }
    private GeminiService service(String provider, HttpClient http) {
        GeminiService facade = new GeminiService(mock(OpenAiService.class));
        ReflectionTestUtils.setField(facade, "httpClient", http);
        ReflectionTestUtils.setField(facade, "geminiApiKey", "test-only-key");
        ReflectionTestUtils.setField(facade, "groqApiKey", "test-only-key");
        facade.setProvider(provider);
        return facade;
    }
    @Test void gemini503AndGroq503SignalOverload() throws Exception {
        for (String provider : new String[]{"gemini", "groq"}) {
            HttpClient http = mock(HttpClient.class);
            var facade = service(provider,http);
            HttpResponse<String> overloaded = response(503,"{}");
            when(http.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
                    .thenReturn(overloaded);
            assertThrows(GeminiOverloadedException.class, () -> facade.generateTravelTips("Sydney","Australia"));
        }
    }
    @Test void connectionErrorsAreMappedToUserFacingFailures() throws Exception {
        HttpClient http = mock(HttpClient.class);
        GeminiService facade = service("gemini",http);
        when(http.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
                .thenThrow(new IOException("offline"));
        assertThrows(AiServiceException.class, () -> facade.generateTravelTips("Sydney","Australia"));
    }
    @Test void interruptedRequestsPreserveThreadInterruptionAndAreNotSuccess() throws Exception {
        HttpClient http = mock(HttpClient.class);
        GeminiService facade = service("groq",http);
        when(http.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
                .thenThrow(new InterruptedException("stopped"));
        try {
            AiServiceException result = assertThrows(AiServiceException.class, () -> facade.generateTravelTips("Sydney","Australia"));
            assertTrue(result.getMessage().contains("interrupted"));
            assertTrue(Thread.currentThread().isInterrupted());
        } finally { Thread.interrupted(); }
    }
    @Test void missingOrBlankHttpPayloadIsNotAcceptedAsTravelAdvice() throws Exception {
        HttpClient http = mock(HttpClient.class);
        GeminiService facade = service("groq",http);
        HttpResponse<String> emptyChoices = response(200, "{\"choices\":[]}");
        when(http.send(any(HttpRequest.class), org.mockito.ArgumentMatchers.<HttpResponse.BodyHandler<String>>any()))
                .thenReturn(emptyChoices);
        assertThrows(AiServiceException.class, () -> facade.generateTravelTips("Sydney","Australia"));
    }
}
