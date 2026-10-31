package com.example.demo.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Flow;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class OpenAiServiceTest {
    private static final String ACTIVITY = """
            {"name":"Harbour walk","note":"An easy walk","category":"ACTIVITY","time":"09:00",
            "duration":90,"estimatedCostPerPerson":0,"latitude":-33.86,"longitude":151.21}
            """;
    private static final URI ENDPOINT = URI.create("https://api.openai.com/v1/responses");
    private final ObjectMapper mapper = new ObjectMapper();
    private HttpClient client;
    private OpenAiService service;
    @TempDir Path uploads;

    @BeforeEach
    void setUp() {
        client = mock(HttpClient.class);
        service = new OpenAiService(client, ENDPOINT, "test-key", "gpt-6-sol", uploads);
    }

    @Test
    void usesResponsesWithStrictSchemaAndReadsMessageAfterReasoning() throws Exception {
        respond(200, completed("{\"activities\":[" + ACTIVITY + "]}"));
        JsonNode activities = mapper.readTree(service.generate("Plan a day", AiResponseFormat.DAY_ACTIVITIES, List.of()));
        assertTrue(activities.isArray());
        assertEquals("Harbour walk", activities.get(0).path("name").stringValue());

        HttpRequest request = request();
        assertEquals(ENDPOINT, request.uri());
        assertEquals(Duration.ofSeconds(30), request.timeout().orElseThrow());
        assertEquals("Bearer test-key", request.headers().firstValue("Authorization").orElseThrow());
        JsonNode body = requestBody(request);
        assertEquals("gpt-6-sol", body.path("model").stringValue());
        assertFalse(body.path("store").booleanValue());
        assertEquals("json_schema", body.at("/text/format/type").stringValue());
        assertTrue(body.at("/text/format/strict").booleanValue());
        assertFalse(body.at("/text/format/schema/additionalProperties").booleanValue());
        assertEquals("Plan a day", body.at("/input/0/content/0/text").stringValue());
    }

    @Test
    @SuppressWarnings("unchecked")
    void timeoutReportsRetryableErrorWithoutInventingAiOutput() throws Exception {
        when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenThrow(new HttpTimeoutException("timed out"));
        AiServiceException error = assertThrows(AiServiceException.class,
                () -> service.generate("Please keep this original input", AiResponseFormat.REPLACEMENT, List.of()));
        assertTrue(error.getMessage().contains("too long"));
        assertTrue(error.getMessage().contains("try"));
        assertEquals(Duration.ofSeconds(30), request().timeout().orElseThrow());
    }

    @Test
    void sendsUploadedImageBytesInsteadOfOnlyCaption() throws Exception {
        byte[] png = Base64.getDecoder().decode("iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAQAAAC1HAwCAAAAC0lEQVR42mP8/x8AAwMCAO+jDd8AAAAASUVORK5CYII=");
        Files.write(uploads.resolve("image.png"), png);
        respond(200, completed(ACTIVITY));

        service.generate("Read this image", AiResponseFormat.REPLACEMENT, List.of("/uploads/image.png"));

        JsonNode body = requestBody(request());
        assertEquals("input_image", body.at("/input/0/content/1/type").stringValue());
        assertEquals("data:image/png;base64," + Base64.getEncoder().encodeToString(png),
                body.at("/input/0/content/1/image_url").stringValue());
    }

    @Test
    void rejectsImagePathTraversalBeforeNetworkAccess() {
        assertThrows(AiServiceException.class, () -> service.generate("Read image", AiResponseFormat.REPLACEMENT,
                List.of("/uploads/../private.png")));
        verifyNoInteractions(client);
    }

    @Test
    void rejectsSymlinkOutsideUploadDirectory() throws Exception {
        Path outside = Files.createTempFile(uploads.getParent(), "private-", ".png");
        try {
            Files.createSymbolicLink(uploads.resolve("escape.png"), outside);
            assertThrows(AiServiceException.class, () -> service.generate("Read image", AiResponseFormat.REPLACEMENT,
                    List.of("/uploads/escape.png")));
            verifyNoInteractions(client);
        } finally {
            Files.deleteIfExists(outside);
        }
    }

    @Test
    void rejectsInvalidImageBytes() throws Exception {
        Files.writeString(uploads.resolve("fake.png"), "not actually an image");
        assertThrows(AiServiceException.class, () -> service.generate("Read image", AiResponseFormat.REPLACEMENT,
                List.of("/uploads/fake.png")));
        verifyNoInteractions(client);
    }

    @Test
    void exposesActionableAuthenticationErrorWithoutLeakingProviderBody() throws Exception {
        respond(401, "{\"error\":{\"message\":\"secret-key-from-provider\"}}");
        AiServiceException error = assertThrows(AiServiceException.class,
                () -> service.generate("Plan", AiResponseFormat.REPLACEMENT, List.of()));
        assertTrue(error.getMessage().contains("OPENAI_API_KEY"));
        assertFalse(error.getMessage().contains("secret-key"));
    }

    @Test
    void reportsRateLimitsWithoutReturningFakeActivities() throws Exception {
        respond(429, "{}");
        AiServiceException error = assertThrows(AiServiceException.class,
                () -> service.generate("Plan", AiResponseFormat.REPLACEMENT, List.of()));
        assertTrue(error.getMessage().contains("limit"));
    }

    @Test
    void rejectsIncompleteResponseEvenWhenItContainsText() throws Exception {
        respond(200, completed(ACTIVITY).replace("\"status\":\"completed\"", "\"status\":\"incomplete\""));
        assertThrows(AiServiceException.class, () -> service.generate("Plan", AiResponseFormat.REPLACEMENT, List.of()));
    }

    @Test
    void handlesRefusalExplicitly() throws Exception {
        respond(200, """
                {"status":"completed","output":[{"type":"message","content":[{"type":"refusal","refusal":"No"}]}]}
                """);
        AiServiceException error = assertThrows(AiServiceException.class,
                () -> service.generate("Plan", AiResponseFormat.REPLACEMENT, List.of()));
        assertTrue(error.getMessage().contains("rephrase"));
    }

    @Test
    void validatesTimeBeforeActivitiesCanBePersisted() throws Exception {
        respond(200, completed(ACTIVITY.replace("09:00", "25:85")));
        assertThrows(AiServiceException.class, () -> service.generate("Plan", AiResponseFormat.REPLACEMENT, List.of()));
    }

    @Test
    void rejectsMalformedOrEmptyOutputs() throws Exception {
        respond(200, completed("not json"));
        assertThrows(AiServiceException.class, () -> service.generate("Plan", AiResponseFormat.REPLACEMENT, List.of()));
        respond(200, completed(""));
        assertThrows(AiServiceException.class, () -> service.generate("Plan", AiResponseFormat.REPLACEMENT, List.of()));
    }

    @Test
    void refusesCallsWithoutKeyAndDefaultsBlankModel() {
        OpenAiService unconfigured = new OpenAiService(client, ENDPOINT, "", "", uploads);
        assertFalse(unconfigured.isAvailable());
        assertEquals("gpt-6-sol", unconfigured.getModel());
        assertThrows(AiServiceException.class, () -> unconfigured.generate("Plan", AiResponseFormat.REPLACEMENT, List.of()));
        verifyNoInteractions(client);
    }

    @Test
    void supportsTravelTipsAndUnknownCoordinates() throws Exception {
        respond(200, completed(ACTIVITY.replace("-33.86", "null").replace("151.21", "null")));
        JsonNode replacement = mapper.readTree(service.generate("Plan", AiResponseFormat.REPLACEMENT, List.of()));
        assertTrue(replacement.path("latitude").isNull());
        String tips = mapper.writeValueAsString(Map.of("visa", "Check official requirements", "currency", "AUD", "tipping", "Optional",
                "safety", "Stay aware", "phrases", "Hello", "transport", "Train", "weather", "Variable", "culture", "Be courteous"));
        respond(200, completed(tips));
        assertEquals("AUD", mapper.readTree(service.generate("Tips", AiResponseFormat.TRAVEL_TIPS, List.of())).path("currency").stringValue());
    }

    @Test
    void facadeDefaultsToOpenAiAndPreservesExistingJsonContract() {
        OpenAiService openAi = mock(OpenAiService.class);
        when(openAi.isAvailable()).thenReturn(true);
        when(openAi.getModel()).thenReturn("gpt-6-sol");
        when(openAi.generate(any(), eq(AiResponseFormat.INSPIRATIONS), eq(List.of()))).thenReturn("[]");
        GeminiService facade = new GeminiService(openAi);
        assertEquals("openai", facade.getProvider());
        assertEquals("gpt-6-sol", facade.getModel());
        assertEquals("[]", facade.processInspiration("TEXT", "A harbour walk", "", "Sydney", "October", "AUD", ""));
        verify(openAi).generate(any(), eq(AiResponseFormat.INSPIRATIONS), eq(List.of()));
        assertThrows(IllegalArgumentException.class, () -> facade.setProvider("unknown"));
    }

    private String completed(String text) {
        return mapper.writeValueAsString(Map.of("status", "completed", "output", List.of(
                Map.of("type", "reasoning", "summary", List.of()),
                Map.of("type", "message", "content", List.of(Map.of("type", "output_text", "text", text))))));
    }

    @SuppressWarnings("unchecked")
    private void respond(int status, String body) throws Exception {
        HttpResponse<String> response = mock(HttpResponse.class);
        when(response.statusCode()).thenReturn(status);
        when(response.body()).thenReturn(body);
        when(client.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(response);
    }

    @SuppressWarnings("unchecked")
    private HttpRequest request() throws Exception {
        ArgumentCaptor<HttpRequest> captor = ArgumentCaptor.forClass(HttpRequest.class);
        verify(client).send(captor.capture(), any(HttpResponse.BodyHandler.class));
        return captor.getValue();
    }

    private JsonNode requestBody(HttpRequest request) {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        request.bodyPublisher().orElseThrow().subscribe(new Flow.Subscriber<ByteBuffer>() {
            public void onSubscribe(Flow.Subscription subscription) { subscription.request(Long.MAX_VALUE); }
            public void onNext(ByteBuffer buffer) { byte[] part = new byte[buffer.remaining()]; buffer.get(part); bytes.writeBytes(part); }
            public void onError(Throwable throwable) { throw new AssertionError(throwable); }
            public void onComplete() { }
        });
        return mapper.readTree(bytes.toString(StandardCharsets.UTF_8));
    }
}
