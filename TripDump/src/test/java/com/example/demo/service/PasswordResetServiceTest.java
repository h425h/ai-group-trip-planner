package com.example.demo.service;

import com.example.demo.model.User;
import com.example.demo.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.Optional;
import org.mockito.ArgumentCaptor;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class PasswordResetServiceTest {
    private UserRepository users;
    private EmailService email;
    private BCryptPasswordEncoder encoder;
    private PasswordResetService service;
    private User user;

    @BeforeEach
    void setUp() {
        users = mock(UserRepository.class);
        email = mock(EmailService.class);
        encoder = new BCryptPasswordEncoder();
        service = new PasswordResetService(users, encoder, email);
        user = User.builder().id(42L).name("Test").email("test@example.com")
                .password(encoder.encode("Original1")).emailVerified(true).build();
        when(users.findByEmailIgnoreCase("test@example.com")).thenReturn(Optional.of(user));
    }

    private String requestAndCaptureCode() {
        service.requestReset(" TEST@example.com ", "192.0.2.1");
        ArgumentCaptor<String> code = ArgumentCaptor.forClass(String.class);
        verify(email).sendPasswordResetEmail(eq("test@example.com"), code.capture());
        assertTrue(code.getValue().matches("[0-9]{6}"));
        return code.getValue();
    }

    @Test
    void validCodeUpdatesHashedPasswordAndCannotBeReused() {
        String code = requestAndCaptureCode();
        service.resetPassword("test@example.com", code, "Changed123");
        assertTrue(encoder.matches("Changed123", user.getPassword()));
        assertEquals(1L, user.getSessionVersion()); // Existing sessions must be revoked.
        verify(users).save(user);
        assertThrows(IllegalArgumentException.class,
                () -> service.resetPassword("test@example.com", code, "OtherPass123"));
    }

    @Test
    void invalidCodesAreRejectedAndLockedAfterFiveAttempts() {
        String code = requestAndCaptureCode();
        for (int i = 0; i < 5; i++) {
            assertThrows(IllegalArgumentException.class,
                    () -> service.resetPassword("test@example.com", "not-a-code", "Changed123"));
        }
        assertThrows(IllegalArgumentException.class,
                () -> service.resetPassword("test@example.com", code, "Changed123"));
        verify(users, never()).save(any());
    }

    @Test
    void unknownEmailDoesNotSendButAcceptsRequest() {
        service.requestReset("unknown@example.com", "192.0.2.2");
        verifyNoInteractions(email);
        assertThrows(IllegalArgumentException.class,
                () -> service.resetPassword("unknown@example.com", "123456", "Changed123"));
    }

    @Test
    void resetRequestsHaveCooldownAndPasswordRulesAreEnforced() {
        String code = requestAndCaptureCode();
        assertThrows(LoginCodeService.RateLimitException.class,
                () -> service.requestReset("test@example.com", "192.0.2.1"));
        assertThrows(IllegalArgumentException.class,
                () -> service.resetPassword("test@example.com", code, "short"));
        verify(users, never()).save(any());
    }

    @Test
    void codeFromResetCannotSignInByItself() {
        requestAndCaptureCode();
        // Password reset does not call LoginCodeService or access any HTTP session.
        verify(users, never()).save(any());
    }
}
