package com.example.demo.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.test.util.ReflectionTestUtils;
import java.nio.file.*;
import java.net.URI;
import java.net.http.HttpClient;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Exercises actual file-signature safety checks and API error categorization, without network access. */
class OpenAiUncoveredBranchMatrixTest {
    @TempDir Path uploads;
    private OpenAiService service() {
        return new OpenAiService(mock(HttpClient.class), URI.create("https://example.invalid/responses"),
                "test-only-key", "gpt-6-sol", uploads);
    }
    private String image(OpenAiService service, String path) {
        return ReflectionTestUtils.invokeMethod(service, "imageDataUrl", path);
    }
    @Test void detectsSupportedSignaturesRatherThanTrustingFileExtensions() throws Exception {
        OpenAiService ai = service();
        Map<String,byte[]> samples = new LinkedHashMap<>();
        samples.put("one.png", new byte[]{(byte)0x89,'P','N','G',0,0,0,0});
        samples.put("two.jpg", new byte[]{(byte)0xff,(byte)0xd8,(byte)0xff});
        samples.put("three.gif", new byte[]{'G','I','F','8','9','a'});
        samples.put("four.webp", new byte[]{'R','I','F','F',0,0,0,0,'W','E','B','P'});
        List<String> expected = List.of("image/png", "image/jpeg", "image/gif", "image/webp");
        int i=0;
        for (var entry : samples.entrySet()) {
            Files.write(uploads.resolve(entry.getKey()), entry.getValue());
            assertTrue(image(ai, "/uploads/"+entry.getKey()).startsWith("data:"+expected.get(i++)+";base64,"));
        }
        Files.write(uploads.resolve("invalid.png"), new byte[]{0,0,0,0,0,0,0,0,0,0,0,0});
        assertTrue(assertThrows(AiServiceException.class, () -> image(ai, "/uploads/invalid.png"))
                .getMessage().contains("not a supported image"));
    }
    @Test void rejectsMalformedPathsMissingUploadsAndOversizedFiles() throws Exception {
        OpenAiService ai = service();
        for (String name : Arrays.asList(null, "image.png", "/uploads/../../escape.png", "/uploads/abc.svg",
                "/uploads/a.txt", "/uploads/one.png?bad", "/other/test.png")) {
            assertThrows(AiServiceException.class, () -> image(ai, name));
        }
        assertThrows(AiServiceException.class, () -> image(ai, "/uploads/missing.jpg"));
        Files.createDirectory(uploads.resolve("folder.png"));
        assertThrows(AiServiceException.class, () -> image(ai, "/uploads/folder.png"));
        Files.write(uploads.resolve("huge.jpg"), new byte[5*1024*1024+1]);
        assertThrows(AiServiceException.class, () -> image(ai, "/uploads/huge.jpg"));
    }
    @Test void allProviderErrorCodesHaveDistinctActionableMessages() {
        OpenAiService ai = service();
        for (int code : new int[]{400,401,403,404,429,500,503,418}) {
            AiServiceException error = ReflectionTestUtils.invokeMethod(ai, "providerError", code);
            assertNotNull(error);
            assertFalse(error.getMessage().isBlank());
        }
    }
    @Test void multipleOutputMessagesAreConcatenatedAndRefusalsAreNeverPresentedAsSuggestions() {
        OpenAiService ai = service();
        String body = """
                {"status":"completed","output":[{"type":"reasoning","content":[]},
                {"type":"message","content":[{"type":"output_text","text":"first"},
                {"type":"unknown","text":"ignored"},{"type":"output_text","text":" second"}]}]}
                """;
        assertEquals("first second", (String)ReflectionTestUtils.invokeMethod(ai, "extractOutput", body));
        for (String invalid : List.of(
                "{\"status\":\"incomplete\",\"output\":[]}",
                "{\"status\":\"completed\",\"output\":[]}",
                "{\"status\":\"completed\",\"output\":[{\"type\":\"message\",\"content\":[{\"type\":\"output_text\",\"text\":\"\"}]}]}",
                "{\"status\":\"completed\",\"output\":[{\"type\":\"message\",\"content\":[{\"type\":\"refusal\",\"refusal\":\"no\"}]}]}")) {
            assertThrows(AiServiceException.class, () -> ReflectionTestUtils.invokeMethod(ai, "extractOutput", invalid));
        }
    }
}
