package com.example.demo.controller;

import com.example.demo.model.TripMember;
import com.example.demo.repository.TripMemberRepository;
import com.example.demo.repository.UploadedMediaRepository;
import com.example.demo.service.UploadedMediaAccess;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.mock.web.MockMultipartFile;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class UploadControllerPrivacyTest {
    @Mock UploadedMediaRepository media;
    @Mock UploadedMediaAccess access;
    @Mock TripMemberRepository members;
    @InjectMocks UploadController controller;

    private final MockMultipartFile sample = new MockMultipartFile("file", "photo.png", "image/png", new byte[]{1, 2, 3});

    @Test
    void anonymousUsersCannotUploadOrDownload() {
        var request = new MockHttpServletRequest();
        assertEquals(401, controller.upload(sample, 7L, request).getStatusCode().value());
        assertEquals(401, controller.download("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa.png", request).getStatusCode().value());
        verifyNoInteractions(media, access, members);
    }

    @Test
    void nonMembersAndViewersCannotUploadToTrip() {
        var request = signedIn(9L);
        assertEquals(403, controller.upload(sample, 7L, request).getStatusCode().value());
        var membership = TripMember.builder().role("VIEWER").build();
        when(members.findByTripIdAndUserId(7L, 9L)).thenReturn(Optional.of(membership));
        assertEquals(403, controller.upload(sample, 7L, request).getStatusCode().value());
        verifyNoInteractions(media);
    }

    @Test
    void unrelatedLoggedInUserCannotDownloadFile() {
        String file = "aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa.png";
        var request = signedIn(9L);
        assertEquals(403, controller.download(file, request).getStatusCode().value());
        verify(access).allowed(file, 9L);
    }

    @Test
    void invalidPathSegmentsAreNotServed() {
        assertEquals(404, controller.download("some-file.html", signedIn(9L)).getStatusCode().value());
        verifyNoInteractions(media, access);
    }

    private static MockHttpServletRequest signedIn(long userId) {
        var request = new MockHttpServletRequest();
        var session = new MockHttpSession();
        session.setAttribute("userId", userId);
        request.setSession(session);
        return request;
    }
}
