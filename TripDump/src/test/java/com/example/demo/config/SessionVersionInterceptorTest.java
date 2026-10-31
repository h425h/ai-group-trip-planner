package com.example.demo.config;

import com.example.demo.model.User;
import com.example.demo.repository.UserRepository;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class SessionVersionInterceptorTest {
    private final UserRepository users = mock(UserRepository.class);
    private final SessionVersionInterceptor guard = new SessionVersionInterceptor(users);

    private MockHttpServletRequest signedIn() {
        var request = new MockHttpServletRequest("GET", "/api/trips");
        request.getSession().setAttribute("userId", 12L);
        request.getSession().setAttribute("sessionVersion", 1L);
        return request;
    }

    @Test void matchingCredentialVersionAllowsSession() throws Exception {
        when(users.findById(12L)).thenReturn(Optional.of(User.builder().id(12L).sessionVersion(1L).build()));
        assertTrue(guard.preHandle(signedIn(), new MockHttpServletResponse(), new Object()));
    }

    @Test void passwordResetRevokesOldSessions() throws Exception {
        when(users.findById(12L)).thenReturn(Optional.of(User.builder().id(12L).sessionVersion(2L).build()));
        var request = signedIn();
        var priorSession = request.getSession();
        var response = new MockHttpServletResponse();
        assertFalse(guard.preHandle(request, response, new Object()));
        assertEquals(401, response.getStatus());
        // The server must invalidate the old session, not merely reject this request.
        assertThrows(IllegalStateException.class, () -> priorSession.getAttribute("userId"));
    }

    @Test void expiredSessionCanStillLogBackIn() throws Exception {
        var request = signedIn();
        request.setRequestURI("/api/auth/login");
        assertTrue(guard.preHandle(request, new MockHttpServletResponse(), new Object()));
        verifyNoInteractions(users);
    }
}
