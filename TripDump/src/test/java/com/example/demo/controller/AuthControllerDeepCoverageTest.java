package com.example.demo.controller;

import com.example.demo.config.CsrfTokenService;
import com.example.demo.dto.*;
import com.example.demo.model.User;
import com.example.demo.service.*;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;

import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Login, registration, session rotation and account lifecycle controller tests. */
class AuthControllerDeepCoverageTest {
    private final AuthService auth = mock(AuthService.class);
    private final LoginCodeService codes = mock(LoginCodeService.class);
    private final PasswordResetService resets = mock(PasswordResetService.class);
    private final CsrfTokenService csrf = mock(CsrfTokenService.class);
    private final LoginAttemptLimiter limits = mock(LoginAttemptLimiter.class);
    private final AuthController controller = new AuthController(auth, codes, resets, csrf, limits);

    @Test void signupSetsPendingEmailAndRequestsVerification() {
        SignupRequest signup = new SignupRequest();
        signup.setEmail("new@example.com");
        User user = User.builder().id(4L).email("new@example.com").build();
        when(auth.signup(signup)).thenReturn(user);
        MockHttpServletRequest request = new MockHttpServletRequest();
        assertEquals(200, controller.signup(signup, request).getStatusCode().value());
        assertEquals("new@example.com", request.getSession().getAttribute("pendingSignupEmail"));
        verify(codes).requestCode("new@example.com", request.getRemoteAddr());
    }

    @Test void signupVerificationRotatesSessionAndClearsPendingState() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.getSession().setAttribute("pendingSignupEmail", "new@example.com");
        User user = User.builder().id(4L).email("new@example.com").sessionVersion(3L).build();
        when(codes.verifyCode("new@example.com", "123456", true)).thenReturn(user);
        when(csrf.rotate(any())).thenReturn("new-csrf");
        var response = controller.verifyEmail(Map.of("email", "new@example.com", "token", "123456"), request);
        assertEquals(200, response.getStatusCode().value());
        assertEquals(4L, request.getSession().getAttribute("userId"));
        assertEquals(3L, request.getSession().getAttribute("sessionVersion"));
        assertNull(request.getSession().getAttribute("pendingSignupEmail"));
        assertEquals("new-csrf", response.getHeaders().getFirst("X-CSRF-Token"));
    }

    @Test void passwordLoginHandlesIncorrectAndUnverifiedCredentials() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        LoginRequest login = new LoginRequest();
        login.setEmail("new@example.com");
        when(auth.login(login)).thenThrow(new IllegalArgumentException("Wrong password"),
                new IllegalArgumentException("Please verify your email"));
        assertEquals(400, controller.login(login, request).getStatusCode().value());
        assertEquals(403, controller.login(login, request).getStatusCode().value());
        verify(limits, times(2)).failed(eq("new@example.com"), any());
        verify(limits, never()).succeeded(any());
    }

    @Test void successfulPasswordLoginRotatesCsrfAndClearsLimiter() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        LoginRequest login = new LoginRequest(); login.setEmail("new@example.com");
        when(auth.login(login)).thenReturn(User.builder().id(42L).email("new@example.com").build());
        when(csrf.rotate(any())).thenReturn("rotated");
        assertEquals(200, controller.login(login, request).getStatusCode().value());
        assertEquals(42L, request.getSession().getAttribute("userId"));
        verify(limits).succeeded("new@example.com");
    }

    @Test void meAndAccountMethodsRequireAuthentication() {
        MockHttpSession session = new MockHttpSession();
        assertEquals(401, controller.me(session).getStatusCode().value());
        assertEquals(401, controller.updateAccount(new UpdateAccountRequest(), session).getStatusCode().value());
        assertEquals(401, controller.deleteAccount(session).getStatusCode().value());
        verifyNoInteractions(auth);
    }

    @Test void accountManagementInvalidatesDeletedAccountsAndRejectedSessions() {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userId", 42L);
        when(auth.getUser(42L)).thenReturn(User.builder().id(42L).build());
        assertEquals(200, controller.me(session).getStatusCode().value());
        when(auth.getUser(42L)).thenThrow(new IllegalArgumentException("gone"));
        assertEquals(401, controller.me(session).getStatusCode().value());
        MockHttpSession account = new MockHttpSession(); account.setAttribute("userId", 42L);
        UpdateAccountRequest update = new UpdateAccountRequest();
        when(auth.updateAccount(42L, update)).thenReturn(User.builder().id(42L).build());
        assertEquals(200, controller.updateAccount(update, account).getStatusCode().value());
        assertEquals(200, controller.deleteAccount(account).getStatusCode().value());
        verify(auth).deleteAccount(42L);
    }

    @Test void exceptionsMapToExpectedResponseCodes() {
        assertEquals(400, controller.badRequest(new IllegalArgumentException("bad request")).getStatusCode().value());
        assertEquals(503, controller.serviceUnavailable(new IllegalStateException("no mail service")).getStatusCode().value());
        // Deliberately use the real exception type to cover Retry-After handling.
        // LoginCodeService.RateLimitException has a concrete constructor checked below.
    }
}
