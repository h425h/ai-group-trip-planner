package com.example.demo.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.*;

class CsrfInterceptorTest {
    private final CsrfTokenService tokens = new CsrfTokenService();
    private final CsrfInterceptor guard = new CsrfInterceptor(tokens);

    @Test void safeReadsNeedNoToken() throws Exception {
        var request = new MockHttpServletRequest("GET", "/api/trips");
        assertTrue(guard.preHandle(request, new MockHttpServletResponse(), new Object()));
        assertNull(request.getSession(false));
    }

    @Test void writesNeedValidTokenEvenWithoutAnOriginHeader() throws Exception {
        var request = new MockHttpServletRequest("POST", "/api/trips");
        var response = new MockHttpServletResponse();
        assertFalse(guard.preHandle(request, response, new Object()));
        assertEquals(403, response.getStatus());
        var token = tokens.token(request.getSession());
        request.addHeader("X-CSRF-Token", "wrong");
        assertFalse(guard.preHandle(request, new MockHttpServletResponse(), new Object()));
        var valid = new MockHttpServletRequest("POST", "/api/trips");
        valid.setSession((org.springframework.mock.web.MockHttpSession) request.getSession());
        valid.addHeader("X-CSRF-Token", token);
        assertTrue(guard.preHandle(valid, new MockHttpServletResponse(), new Object()));
    }

    @Test void crossSiteWritesFailEvenWithAValidToken() throws Exception {
        var request = new MockHttpServletRequest("DELETE", "/api/trips/7");
        request.addHeader("X-CSRF-Token", tokens.token(request.getSession()));
        request.addHeader("Sec-Fetch-Site", "cross-site");
        var response = new MockHttpServletResponse();
        assertFalse(guard.preHandle(request, response, new Object()));
        assertEquals(403, response.getStatus());
    }

    @Test void tokenRotationInvalidatesTheOldToken() throws Exception {
        var request = new MockHttpServletRequest("POST", "/api/auth/login");
        String oldToken = tokens.token(request.getSession());
        String rotated = tokens.rotate(request.getSession());
        assertNotEquals(oldToken, rotated);
        request.addHeader("X-CSRF-Token", oldToken);
        assertFalse(guard.preHandle(request, new MockHttpServletResponse(), new Object()));
        var valid = new MockHttpServletRequest("POST", "/api/auth/login");
        valid.setSession((org.springframework.mock.web.MockHttpSession) request.getSession());
        valid.addHeader("X-CSRF-Token", rotated);
        assertTrue(guard.preHandle(valid, new MockHttpServletResponse(), new Object()));
    }
}
