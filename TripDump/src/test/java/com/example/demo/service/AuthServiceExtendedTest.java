package com.example.demo.service;

import com.example.demo.dto.*;
import com.example.demo.model.*;
import com.example.demo.repository.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceExtendedTest {
    @Mock UserRepository users;
    @Mock BCryptPasswordEncoder encoder;
    @Mock InvitationRepository invitations;
    @Mock TripMemberRepository members;
    @Mock EmailService emails;
    @Mock VoteRepository votes;
    @Mock ExpenseShareRepository shares;
    @Mock ExpenseRepository expenses;
    @Mock ItineraryStopRepository stops;
    @Mock InspirationRepository inspirations;
    @Mock NotificationRepository notifications;
    @InjectMocks AuthService service;

    private static SignupRequest signup(String name, String email, String password) {
        var input = new SignupRequest();
        input.setName(name); input.setEmail(email); input.setPassword(password);
        return input;
    }
    private static User user() { return User.builder().id(7L).name("Member").email("member@example.com").password("encoded").emailVerified(true).build(); }

    @Test void signupRejectsMissingIdentityAndWeakPasswords() {
        assertThrows(IllegalArgumentException.class, () -> service.signup(signup("M", "", "Secure123")));
        assertThrows(IllegalArgumentException.class, () -> service.signup(signup("", "m@example.com", "Secure123")));
        for (String password : List.of("short", "lowercase12", "UPPERCASE12", "NoNumber")) {
            assertThrows(IllegalArgumentException.class, () -> service.signup(signup("M", "m@example.com", password)));
        }
        verifyNoInteractions(users);
    }
    @Test void signupNormalisesEmailAndHashesPassword() {
        when(encoder.encode("Secure123")).thenReturn("encoded");
        when(users.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        User created = service.signup(signup("Member", " MEMBER@example.com ", "Secure123"));
        assertEquals("member@example.com", created.getEmail());
        assertEquals("encoded", created.getPassword());
        assertFalse(created.isEmailVerified());
    }
    @Test void duplicateEmailIsRejected() {
        when(users.findByEmailIgnoreCase("member@example.com")).thenReturn(Optional.of(user()));
        assertThrows(IllegalArgumentException.class, () -> service.signup(signup("Member", "member@example.com", "Secure123")));
        verify(users, never()).save(any());
    }
    @Test void loginRequiresPasswordAndVerifiedEmail() {
        LoginRequest input = new LoginRequest();
        input.setEmail("member@example.com"); input.setPassword("Secure123");
        assertThrows(IllegalArgumentException.class, () -> service.login(input));
        when(users.findByEmailIgnoreCase("member@example.com")).thenReturn(Optional.of(user()));
        assertThrows(IllegalArgumentException.class, () -> service.login(input));
        when(encoder.matches("Secure123", "encoded")).thenReturn(true);
        User unverified = user(); unverified.setEmailVerified(false);
        when(users.findByEmailIgnoreCase("member@example.com")).thenReturn(Optional.of(unverified));
        assertThrows(IllegalArgumentException.class, () -> service.login(input));
        when(users.findByEmailIgnoreCase("member@example.com")).thenReturn(Optional.of(user()));
        assertEquals(7L, service.login(input).getId());
    }
    @Test void updateAccountRejectsChangingLoginEmail() {
        when(users.findById(7L)).thenReturn(Optional.of(user()));
        var input = new UpdateAccountRequest(); input.setEmail("different@example.com");
        assertThrows(IllegalArgumentException.class, () -> service.updateAccount(7L, input));
    }
    @Test void updateAccountChangesPreferencesAndRevokesOldSessionsOnPasswordChange() {
        User existing = user();
        when(users.findById(7L)).thenReturn(Optional.of(existing));
        when(encoder.matches("Old12345", "encoded")).thenReturn(true);
        when(encoder.encode("Newpass123")).thenReturn("newhash");
        when(users.save(existing)).thenReturn(existing);
        var input = new UpdateAccountRequest();
        input.setName("New Name"); input.setCurrentPassword("Old12345"); input.setPassword("Newpass123");
        input.setDefaultCurrency("EUR"); input.setAvatarColor("#123456"); input.setTimezone("Australia/Sydney");
        input.setDefaultBudget(-1); input.setProfilePicture(" ");
        User updated = service.updateAccount(7L, input);
        assertEquals("New Name", updated.getName());
        assertEquals("EUR", updated.getDefaultCurrency());
        assertEquals("newhash", updated.getPassword());
        assertEquals(1L, updated.getSessionVersion());
        assertNull(updated.getDefaultBudget());
        assertNull(updated.getProfilePicture());
    }
    @Test void accountDeletionRequiresOwnershipTransfer() {
        User existing = user();
        when(users.findById(7L)).thenReturn(Optional.of(existing));
        when(members.findByUserId(7L)).thenReturn(List.of(TripMember.builder().user(existing).role("OWNER").build()));
        assertThrows(IllegalArgumentException.class, () -> service.deleteAccount(7L));
        verify(users, never()).delete(any());
    }
    @Test void nonOwnerAccountDeletionClearsDependents() {
        User existing = user();
        when(users.findById(7L)).thenReturn(Optional.of(existing));
        when(members.findByUserId(7L)).thenReturn(List.of(TripMember.builder().user(existing).role("EDITOR").build()));
        service.deleteAccount(7L);
        verify(notifications).deleteByUserId(7L);
        verify(votes).deleteByUserId(7L);
        verify(shares).deleteByUserId(7L);
        verify(members).deleteByUserId(7L);
        verify(inspirations).deleteByAddedById(7L);
        verify(users).delete(existing);
    }
    @Test void missingUserLookupIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> service.getUser(99L));
        when(users.findById(7L)).thenReturn(Optional.of(user()));
        assertEquals(7L, service.getUser(7L).getId());
    }
}
