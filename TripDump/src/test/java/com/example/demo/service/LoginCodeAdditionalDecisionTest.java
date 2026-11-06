package com.example.demo.service;

import com.example.demo.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Cover email, throttling and display-name decision boundaries without sending real email. */
class LoginCodeAdditionalDecisionTest {
    UserRepository users;
    EmailService email;
    LoginCodeService service;

    @BeforeEach void setup() {
        users = mock(UserRepository.class);
        email = mock(EmailService.class);
        service = new LoginCodeService(users, new BCryptPasswordEncoder(4), email);
    }

    private String newCode(String address, String ip) {
        service.requestCode(address, ip);
        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(email).sendVerificationEmail(eq(address), captor.capture());
        return captor.getValue();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Deque<Instant>> history(String field) {
        return (Map<String, Deque<Instant>>) ReflectionTestUtils.getField(service, field);
    }

    @Test void normalizationRejectsNullMalformedAndOversizedEmailAddresses() {
        assertThrows(IllegalArgumentException.class, () -> LoginCodeService.normalize(null));
        for (String invalid : new String[]{"", "no-at-symbol", "a@b", "x y@domain.com",
                "x@two@domain.com", "a".repeat(250) + "@domain.com"}) {
            assertThrows(IllegalArgumentException.class, () -> LoginCodeService.normalize(invalid), invalid);
        }
        assertEquals("hello@example.com", LoginCodeService.normalize(" HELLO@EXAMPLE.COM "));
    }

    @Test void incorrectNullShortAndNonnumericCodesNeverVerifyAnAccount() {
        String code = newCode("one@example.com", "ip-1");
        for (String bad : new String[]{"", "1", "ABCDEF"}) {
            assertThrows(IllegalArgumentException.class,
                    () -> service.verifyCode("one@example.com", bad));
        }
        assertThrows(IllegalArgumentException.class, () -> service.verifyCode("one@example.com", null));
        assertNotNull(code);
        verifyNoInteractions(users);
    }

    @Test void perEmailHourlyLimitIsEnforcedAfterResendCooldown() {
        Deque<Instant> previous = new ArrayDeque<>();
        for (int i = 0; i < 6; i++) previous.add(Instant.now().minusSeconds(120 + i));
        history("sends").put("rate@example.com", previous);
        assertThrows(LoginCodeService.RateLimitException.class,
                () -> service.requestCode("rate@example.com", "fresh-ip"));
        verifyNoInteractions(email);
    }

    @Test void perClientHourlyLimitIsIndependentOfEmailAddress() {
        Deque<Instant> previous = new ArrayDeque<>();
        for (int i = 0; i < 20; i++) previous.add(Instant.now().minusSeconds(120 + i));
        history("clientSends").put("shared-ip", previous);
        assertThrows(LoginCodeService.RateLimitException.class,
                () -> service.requestCode("new@example.com", "shared-ip"));
        verifyNoInteractions(email);
    }

    @Test void expiredRateLimitHistoryIsPrunedBeforeNewDelivery() {
        Deque<Instant> oldEmailHistory = new ArrayDeque<>();
        oldEmailHistory.add(Instant.now().minusSeconds(3700));
        Deque<Instant> oldClientHistory = new ArrayDeque<>();
        oldClientHistory.add(Instant.now().minusSeconds(3700));
        history("sends").put("reused@example.com", oldEmailHistory);
        history("clientSends").put("client-ip", oldClientHistory);
        service.requestCode("reused@example.com", "client-ip");
        verify(email).sendVerificationEmail(eq("reused@example.com"), anyString());
    }

    @Test void displayNameRejectsOneCharacterOversizedAndControlCharacters() {
        when(users.findByEmailIgnoreCase(anyString())).thenReturn(Optional.empty());
        int n = 0;
        for (String invalid : new String[]{"X", "X".repeat(81), "Good\nName"}) {
            String address = "name" + n++ + "@example.com";
            String code = newCode(address, "client-" + n);
            assertThrows(IllegalArgumentException.class,
                    () -> service.verifyCode(address, code, false, invalid));
            clearInvocations(email);
        }
        verify(users, never()).save(any());
    }
}
