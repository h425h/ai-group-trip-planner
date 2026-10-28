package com.example.demo.service;

import com.example.demo.dto.LoginRequest;
import com.example.demo.dto.SignupRequest;
import com.example.demo.dto.UpdateAccountRequest;
import com.example.demo.model.TripMember;
import com.example.demo.model.User;
import com.example.demo.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock private UserRepository userRepository;
    @Mock private BCryptPasswordEncoder passwordEncoder;
    @Mock private InvitationRepository invitationRepository;
    @Mock private TripMemberRepository tripMemberRepository;
    @Mock private EmailService emailService;
    @Mock private VoteRepository voteRepository;
    @Mock private ExpenseShareRepository expenseShareRepository;
    @Mock private ExpenseRepository expenseRepository;
    @Mock private ItineraryStopRepository itineraryStopRepository;
    @Mock private InspirationRepository inspirationRepository;
    @Mock private NotificationRepository notificationRepository;

    @InjectMocks private AuthService authService;

    private User existingUser;

    @BeforeEach
    void setUp() {
        existingUser = User.builder()
                .id(1L).name("Alice").email("alice@test.com")
                .password("encoded").emailVerified(true)
                .build();
    }

    @Test
    void signup_shouldCreateUser() {
        SignupRequest req = new SignupRequest();
        req.setName("Bob");
        req.setEmail("bob@test.com");
        req.setPassword("Password1");

        when(userRepository.existsByEmail("bob@test.com")).thenReturn(false);
        when(passwordEncoder.encode("Password1")).thenReturn("encoded");
        when(userRepository.save(any(User.class))).thenAnswer(inv -> {
            User u = inv.getArgument(0);
            u.setId(2L);
            return u;
        });

        User result = authService.signup(req);

        assertNotNull(result);
        assertEquals("Bob", result.getName());
        verify(emailService).sendVerificationEmail(eq("bob@test.com"), anyString());
    }

    @Test
    void signup_shouldThrow_whenEmailBlank() {
        SignupRequest req = new SignupRequest();
        req.setName("Bob");
        req.setEmail("");
        req.setPassword("Password1");

        assertThrows(IllegalArgumentException.class, () -> authService.signup(req));
    }

    @Test
    void signup_shouldThrow_whenNameBlank() {
        SignupRequest req = new SignupRequest();
        req.setName("");
        req.setEmail("bob@test.com");
        req.setPassword("Password1");

        assertThrows(IllegalArgumentException.class, () -> authService.signup(req));
    }

    @Test
    void signup_shouldThrow_whenEmailInUse() {
        SignupRequest req = new SignupRequest();
        req.setName("Bob");
        req.setEmail("alice@test.com");
        req.setPassword("Password1");

        when(userRepository.existsByEmail("alice@test.com")).thenReturn(true);

        assertThrows(IllegalArgumentException.class, () -> authService.signup(req));
    }

    @Test
    void signup_shouldThrow_whenPasswordTooShort() {
        SignupRequest req = new SignupRequest();
        req.setName("Bob");
        req.setEmail("bob@test.com");
        req.setPassword("Ab1");

        assertThrows(IllegalArgumentException.class, () -> authService.signup(req));
    }

    @Test
    void signup_shouldThrow_whenPasswordNoUppercase() {
        SignupRequest req = new SignupRequest();
        req.setName("Bob");
        req.setEmail("bob@test.com");
        req.setPassword("password1");

        assertThrows(IllegalArgumentException.class, () -> authService.signup(req));
    }

    @Test
    void signup_shouldThrow_whenPasswordNoLowercase() {
        SignupRequest req = new SignupRequest();
        req.setName("Bob");
        req.setEmail("bob@test.com");
        req.setPassword("PASSWORD1");

        assertThrows(IllegalArgumentException.class, () -> authService.signup(req));
    }

    @Test
    void signup_shouldThrow_whenPasswordNoDigit() {
        SignupRequest req = new SignupRequest();
        req.setName("Bob");
        req.setEmail("bob@test.com");
        req.setPassword("Password");

        assertThrows(IllegalArgumentException.class, () -> authService.signup(req));
    }

    @Test
    void login_shouldReturnUser_whenValid() {
        LoginRequest req = new LoginRequest();
        req.setEmail("alice@test.com");
        req.setPassword("Password1");

        when(userRepository.findByEmail("alice@test.com")).thenReturn(Optional.of(existingUser));
        when(passwordEncoder.matches("Password1", "encoded")).thenReturn(true);

        User result = authService.login(req);

        assertEquals("Alice", result.getName());
    }

    @Test
    void login_shouldThrow_whenEmailNotFound() {
        LoginRequest req = new LoginRequest();
        req.setEmail("nobody@test.com");
        req.setPassword("Password1");

        when(userRepository.findByEmail("nobody@test.com")).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class, () -> authService.login(req));
    }

    @Test
    void login_shouldThrow_whenPasswordWrong() {
        LoginRequest req = new LoginRequest();
        req.setEmail("alice@test.com");
        req.setPassword("WrongPass1");

        when(userRepository.findByEmail("alice@test.com")).thenReturn(Optional.of(existingUser));
        when(passwordEncoder.matches("WrongPass1", "encoded")).thenReturn(false);

        assertThrows(IllegalArgumentException.class, () -> authService.login(req));
    }

    @Test
    void login_shouldThrow_whenNotVerified() {
        existingUser.setEmailVerified(false);
        LoginRequest req = new LoginRequest();
        req.setEmail("alice@test.com");
        req.setPassword("Password1");

        when(userRepository.findByEmail("alice@test.com")).thenReturn(Optional.of(existingUser));
        when(passwordEncoder.matches("Password1", "encoded")).thenReturn(true);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () -> authService.login(req));
        assertTrue(ex.getMessage().contains("verify"));
    }

    @Test
    void verifyEmail_shouldVerifyUser() {
        existingUser.setEmailVerified(false);
        existingUser.setVerificationToken("ABC123");
        when(userRepository.findByVerificationToken("ABC123")).thenReturn(Optional.of(existingUser));
        when(userRepository.save(any())).thenReturn(existingUser);

        User result = authService.verifyEmail("ABC123");

        assertTrue(result.isEmailVerified());
        assertNull(result.getVerificationToken());
    }

    @Test
    void verifyEmail_shouldThrow_whenInvalidToken() {
        when(userRepository.findByVerificationToken("INVALID")).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class, () -> authService.verifyEmail("INVALID"));
    }

    @Test
    void resendVerification_shouldSendEmail() {
        existingUser.setEmailVerified(false);
        when(userRepository.findByEmail("alice@test.com")).thenReturn(Optional.of(existingUser));

        authService.resendVerification("alice@test.com");

        verify(emailService).sendVerificationEmail(eq("alice@test.com"), anyString());
    }

    @Test
    void resendVerification_shouldThrow_whenAlreadyVerified() {
        when(userRepository.findByEmail("alice@test.com")).thenReturn(Optional.of(existingUser));

        assertThrows(IllegalArgumentException.class, () -> authService.resendVerification("alice@test.com"));
    }

    @Test
    void resendVerification_shouldThrow_whenNotFound() {
        when(userRepository.findByEmail("nobody@test.com")).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class, () -> authService.resendVerification("nobody@test.com"));
    }

    @Test
    void updateAccount_shouldUpdateName() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(existingUser));
        when(userRepository.save(any())).thenReturn(existingUser);

        UpdateAccountRequest req = new UpdateAccountRequest();
        req.setName("Alice Updated");

        User result = authService.updateAccount(1L, req);

        assertEquals("Alice Updated", result.getName());
    }

    @Test
    void updateAccount_shouldRejectDuplicateEmail() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(existingUser));
        when(userRepository.existsByEmail("taken@test.com")).thenReturn(true);

        UpdateAccountRequest req = new UpdateAccountRequest();
        req.setEmail("taken@test.com");

        assertThrows(IllegalArgumentException.class, () -> authService.updateAccount(1L, req));
    }

    @Test
    void updateAccount_shouldChangeEmail_andRequireReverification() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(existingUser));
        when(userRepository.existsByEmail("newemail@test.com")).thenReturn(false);
        when(userRepository.save(any())).thenReturn(existingUser);

        UpdateAccountRequest req = new UpdateAccountRequest();
        req.setEmail("newemail@test.com");

        authService.updateAccount(1L, req);

        assertFalse(existingUser.isEmailVerified());
        verify(emailService).sendVerificationEmail(eq("newemail@test.com"), anyString());
    }

    @Test
    void updateAccount_shouldChangePassword_whenCurrentPasswordCorrect() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(existingUser));
        when(passwordEncoder.matches("Current1", "encoded")).thenReturn(true);
        when(passwordEncoder.encode("NewPassword1")).thenReturn("newencoded");
        when(userRepository.save(any())).thenReturn(existingUser);

        UpdateAccountRequest req = new UpdateAccountRequest();
        req.setCurrentPassword("Current1");
        req.setPassword("NewPassword1");

        authService.updateAccount(1L, req);

        assertEquals("newencoded", existingUser.getPassword());
    }

    @Test
    void updateAccount_shouldThrow_whenCurrentPasswordWrong() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(existingUser));
        when(passwordEncoder.matches("Wrong1", "encoded")).thenReturn(false);

        UpdateAccountRequest req = new UpdateAccountRequest();
        req.setCurrentPassword("Wrong1");
        req.setPassword("NewPassword1");

        assertThrows(IllegalArgumentException.class, () -> authService.updateAccount(1L, req));
    }

    @Test
    void updateAccount_shouldUpdateOptionalFields() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(existingUser));
        when(userRepository.save(any())).thenReturn(existingUser);

        UpdateAccountRequest req = new UpdateAccountRequest();
        req.setDefaultCurrency("EUR");
        req.setAvatarColor("#FF0000");
        req.setTimezone("US/Pacific");
        req.setDefaultBudget(5000);
        req.setProfilePicture("pic.jpg");

        authService.updateAccount(1L, req);

        assertEquals("EUR", existingUser.getDefaultCurrency());
        assertEquals("#FF0000", existingUser.getAvatarColor());
        assertEquals("US/Pacific", existingUser.getTimezone());
        assertEquals(5000, existingUser.getDefaultBudget());
        assertEquals("pic.jpg", existingUser.getProfilePicture());
    }

    @Test
    void updateAccount_shouldClearProfilePicture_whenBlank() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(existingUser));
        when(userRepository.save(any())).thenReturn(existingUser);

        UpdateAccountRequest req = new UpdateAccountRequest();
        req.setProfilePicture("");

        authService.updateAccount(1L, req);

        assertNull(existingUser.getProfilePicture());
    }

    @Test
    void updateAccount_shouldClearDefaultBudget_whenZeroOrNegative() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(existingUser));
        when(userRepository.save(any())).thenReturn(existingUser);

        UpdateAccountRequest req = new UpdateAccountRequest();
        req.setDefaultBudget(0);

        authService.updateAccount(1L, req);

        assertNull(existingUser.getDefaultBudget());
    }

    @Test
    void deleteAccount_shouldDelete() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(existingUser));
        when(tripMemberRepository.findByUserId(1L)).thenReturn(List.of());

        authService.deleteAccount(1L);

        verify(notificationRepository).deleteByUserId(1L);
        verify(voteRepository).deleteByUserId(1L);
        verify(expenseShareRepository).deleteByUserId(1L);
        verify(tripMemberRepository).deleteByUserId(1L);
        verify(inspirationRepository).deleteByAddedById(1L);
        verify(userRepository).delete(existingUser);
    }

    @Test
    void deleteAccount_shouldThrow_whenOwnsTrips() {
        TripMember owned = TripMember.builder().role("OWNER").build();
        when(userRepository.findById(1L)).thenReturn(Optional.of(existingUser));
        when(tripMemberRepository.findByUserId(1L)).thenReturn(List.of(owned));

        assertThrows(IllegalArgumentException.class, () -> authService.deleteAccount(1L));
    }

    @Test
    void getUser_shouldReturnUser() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(existingUser));
        assertEquals("Alice", authService.getUser(1L).getName());
    }

    @Test
    void getUser_shouldThrow_whenNotFound() {
        when(userRepository.findById(999L)).thenReturn(Optional.empty());
        assertThrows(IllegalArgumentException.class, () -> authService.getUser(999L));
    }
}
