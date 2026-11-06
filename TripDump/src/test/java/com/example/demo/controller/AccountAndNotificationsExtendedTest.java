package com.example.demo.controller;

import com.example.demo.config.CsrfTokenService;
import com.example.demo.dto.*;
import com.example.demo.model.*;
import com.example.demo.service.*;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Authentication lifecycle and notification permissions without a running web server. */
class AccountAndNotificationsExtendedTest {
    @Test void accountEndpointsRejectAnonymousSessions() {
        AuthController controller = new AuthController(mock(AuthService.class), mock(LoginCodeService.class),
                mock(PasswordResetService.class), mock(CsrfTokenService.class), mock(LoginAttemptLimiter.class));
        MockHttpSession session = new MockHttpSession();
        assertEquals(401, controller.me(session).getStatusCode().value());
        assertEquals(401, controller.updateAccount(new UpdateAccountRequest(), session).getStatusCode().value());
        assertEquals(401, controller.deleteAccount(session).getStatusCode().value());
    }
    @Test void accountUpdatesAndLogoutManageSession() {
        AuthService auth = mock(AuthService.class);
        AuthController controller = new AuthController(auth, mock(LoginCodeService.class), mock(PasswordResetService.class),
                mock(CsrfTokenService.class), mock(LoginAttemptLimiter.class));
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userId", 42L);
        User member = User.builder().id(42L).email("member@example.com").build();
        when(auth.getUser(42L)).thenReturn(member);
        assertEquals(200, controller.me(session).getStatusCode().value());
        var update = new UpdateAccountRequest(); update.setName("Renamed");
        assertEquals(200, controller.updateAccount(update, session).getStatusCode().value());
        verify(auth).updateAccount(42L, update);
        assertEquals(200, controller.logout(session).getStatusCode().value());
        assertTrue(session.isInvalid());
    }
    @Test void accountDeletionRevokesSession() {
        AuthService auth = mock(AuthService.class);
        AuthController controller = new AuthController(auth, mock(LoginCodeService.class), mock(PasswordResetService.class),
                mock(CsrfTokenService.class), mock(LoginAttemptLimiter.class));
        MockHttpSession session = new MockHttpSession(); session.setAttribute("userId", 42L);
        assertEquals(200, controller.deleteAccount(session).getStatusCode().value());
        verify(auth).deleteAccount(42L);
        assertTrue(session.isInvalid());
    }
    @Test void signupAndCodeRequestDoNotAuthenticateBeforeVerification() {
        AuthService auth = mock(AuthService.class);
        LoginCodeService codes = mock(LoginCodeService.class);
        AuthController controller = new AuthController(auth, codes, mock(PasswordResetService.class),
                mock(CsrfTokenService.class), mock(LoginAttemptLimiter.class));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRemoteAddr("127.0.0.1");
        var signup = new SignupRequest(); signup.setEmail("member@example.com"); signup.setName("Member");
        when(auth.signup(signup)).thenReturn(User.builder().id(42L).email("member@example.com").build());
        assertEquals(200, controller.signup(signup, request).getStatusCode().value());
        assertNull(request.getSession().getAttribute("userId"));
        assertEquals("member@example.com", request.getSession().getAttribute("pendingSignupEmail"));
        assertEquals(200, controller.requestCode(Map.of("email", "member@example.com"), request).getStatusCode().value());
        verify(codes, times(2)).requestCode("member@example.com", "127.0.0.1");
    }
    @Test void loginRejectsIncorrectPasswordAndTracksFailure() {
        AuthService auth = mock(AuthService.class);
        LoginAttemptLimiter limiter = mock(LoginAttemptLimiter.class);
        AuthController controller = new AuthController(auth, mock(LoginCodeService.class),
                mock(PasswordResetService.class), mock(CsrfTokenService.class), limiter);
        var input = new LoginRequest(); input.setEmail("member@example.com"); input.setPassword("wrong");
        when(auth.login(input)).thenThrow(new IllegalArgumentException("Invalid email or password"));
        MockHttpServletRequest request = new MockHttpServletRequest();
        assertEquals(400, controller.login(input, request).getStatusCode().value());
        verify(limiter).failed(eq("member@example.com"), anyString());
    }
    @Test void notificationEndpointsEnforceAuthenticationAndDelegate() {
        NotificationService service = mock(NotificationService.class);
        NotificationController controller = new NotificationController(service);
        MockHttpSession anonymous = new MockHttpSession();
        assertEquals(401, controller.getNotifications(anonymous).getStatusCode().value());
        assertEquals(401, controller.markNotificationRead(10L, anonymous).getStatusCode().value());
        assertEquals(401, controller.markAllRead(anonymous).getStatusCode().value());
        assertEquals(401, controller.clearAll(anonymous).getStatusCode().value());
        MockHttpSession authenticated = new MockHttpSession(); authenticated.setAttribute("userId", 42L);
        when(service.getNotifications(42L)).thenReturn(List.of());
        when(service.getUnreadCount(42L)).thenReturn(2);
        var result = controller.getNotifications(authenticated);
        assertEquals(200, result.getStatusCode().value());
        assertEquals(2, ((Map<?, ?>) result.getBody()).get("unreadCount"));
        assertEquals(200, controller.markNotificationRead(10L, authenticated).getStatusCode().value());
        assertEquals(200, controller.markAllRead(authenticated).getStatusCode().value());
        assertEquals(200, controller.clearAll(authenticated).getStatusCode().value());
        verify(service).markRead(10L, 42L);
        verify(service).markAllRead(42L);
        verify(service).clearAll(42L);
    }
}
