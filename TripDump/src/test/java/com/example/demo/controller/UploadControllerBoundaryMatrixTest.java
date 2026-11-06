package com.example.demo.controller;

import com.example.demo.model.*;
import com.example.demo.repository.*;
import com.example.demo.service.UploadedMediaAccess;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.multipart.MultipartFile;
import java.io.File;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Upload restrictions and download access are checked with real temporary uploaded files. */
class UploadControllerBoundaryMatrixTest {
    private final UploadedMediaRepository media = mock(UploadedMediaRepository.class);
    private final UploadedMediaAccess access = mock(UploadedMediaAccess.class);
    private final TripMemberRepository members = mock(TripMemberRepository.class);
    private final UploadController controller = new UploadController(media, access, members);
    private MockHttpServletRequest signedIn() {
        var r = new MockHttpServletRequest();
        var s = new MockHttpSession(); s.setAttribute("userId", 8L); r.setSession(s);
        return r;
    }
    private MockMultipartFile image() { return new MockMultipartFile("file", "photo.png", "image/png", new byte[]{1,2,3}); }

    @Test void rejectsEmptyOversizedUnsupportedAndUntrustedUploads() {
        MockHttpServletRequest signed = signedIn();
        assertEquals(401, controller.upload(image(), null, new MockHttpServletRequest()).getStatusCode().value());
        assertEquals(400, controller.upload(new MockMultipartFile("file", "none.png", "image/png", new byte[]{}), null, signed).getStatusCode().value());
        MultipartFile large = mock(MultipartFile.class);
        when(large.isEmpty()).thenReturn(false);
        when(large.getSize()).thenReturn(5L * 1024 * 1024 + 1);
        assertEquals(400, controller.upload(large, null, signed).getStatusCode().value());
        assertEquals(400, controller.upload(new MockMultipartFile("file", "data.txt", "text/plain", new byte[]{1}), null, signed).getStatusCode().value());
        assertEquals(400, controller.upload(new MockMultipartFile("file", "unknown", null, new byte[]{1}), null, signed).getStatusCode().value());
        assertEquals(403, controller.upload(image(), 3L, signed).getStatusCode().value());
        when(members.findByTripIdAndUserId(3L,8L)).thenReturn(Optional.of(TripMember.builder().role("VIEWER").build()));
        assertEquals(403, controller.upload(image(), 3L, signed).getStatusCode().value());
        verifyNoInteractions(media);
    }

    @Test void successfulUploadCanOnlyBeDownloadedByAuthorizedUser() throws Exception {
        MockHttpServletRequest signed = signedIn();
        when(members.findByTripIdAndUserId(3L,8L)).thenReturn(Optional.of(TripMember.builder().role("EDITOR").build()));
        var response = controller.upload(image(), 3L, signed);
        assertEquals(200, response.getStatusCode().value());
        @SuppressWarnings("unchecked") Map<String,String> payload = (Map<String,String>) response.getBody();
        assertNotNull(payload);
        String filename = payload.get("url").substring("/uploads/".length());
        Path path = Path.of("uploads").toAbsolutePath().resolve(filename);
        try {
            when(access.allowed(filename,8L)).thenReturn(Optional.of(new UploadedMedia(filename,8L,3L,"image/png")));
            var allowed = controller.download(filename, signed);
            assertEquals(200, allowed.getStatusCode().value());
            assertEquals("nosniff", allowed.getHeaders().getFirst("X-Content-Type-Options"));
            assertEquals(3L, allowed.getHeaders().getContentLength());
            assertEquals(403, controller.download(filename, newRequestWithUser(9L)).getStatusCode().value());
            assertEquals(401, controller.download(filename, new MockHttpServletRequest()).getStatusCode().value());
        } finally { Files.deleteIfExists(path); }
    }
    private MockHttpServletRequest newRequestWithUser(long id) {
        MockHttpServletRequest r = new MockHttpServletRequest();
        MockHttpSession session = new MockHttpSession();session.setAttribute("userId", id);r.setSession(session);return r;
    }

    @Test void nonexistentUploadsAndFailedFileTransfersNeverReturnSuccess() throws Exception {
        String missing = UUID.randomUUID() + ".png";
        when(access.allowed(missing,8L)).thenReturn(Optional.of(new UploadedMedia(missing,8L,3L,"image/png")));
        assertEquals(404, controller.download(missing, signedIn()).getStatusCode().value());
        assertEquals(404, controller.download("../../example.txt", signedIn()).getStatusCode().value());
        MultipartFile broken = mock(MultipartFile.class);
        when(broken.isEmpty()).thenReturn(false);
        when(broken.getSize()).thenReturn(3L);
        when(broken.getContentType()).thenReturn("image/png");
        doThrow(new IOException("broken stream")).when(broken).transferTo(any(File.class));
        assertEquals(500, controller.upload(broken, null, signedIn()).getStatusCode().value());
    }
}
