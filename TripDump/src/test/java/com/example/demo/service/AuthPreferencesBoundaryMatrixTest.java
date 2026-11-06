package com.example.demo.service;

import com.example.demo.dto.UpdateAccountRequest;
import com.example.demo.model.User;
import com.example.demo.repository.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Account update combinations and password session invalidation boundaries. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class AuthPreferencesBoundaryMatrixTest {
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
    private User existing() {
        User u = User.builder().id(8L).name("Original").email("person@example.com")
                .password("oldhash").emailVerified(true).build();
        when(users.findById(8L)).thenReturn(Optional.of(u));
        when(users.save(any(User.class))).thenAnswer(inv -> inv.getArgument(0));
        return u;
    }
    @Test void absentBlankAndSameEmailUpdatesDoNotChangeIdentity() {
        User u = existing();
        assertEquals("Original", service.updateAccount(8L, new UpdateAccountRequest()).getName());
        var r = new UpdateAccountRequest();
        r.setName(" ");r.setEmail(" ");r.setPassword(" ");
        assertEquals("Original", service.updateAccount(8L, r).getName());
        r.setEmail(" PERSON@EXAMPLE.COM ");
        assertEquals("person@example.com", service.updateAccount(8L, r).getEmail());
        r.setEmail("other@example.com");
        assertThrows(IllegalArgumentException.class, () -> service.updateAccount(8L, r));
        verify(users, times(3)).save(u);
    }
    @Test void passwordChangesRequireCurrentProofAndBumpExistingVersion() {
        User u = existing(); u.setSessionVersion(7L);
        var r = new UpdateAccountRequest();r.setPassword("Newsecure123");
        assertThrows(IllegalArgumentException.class, () -> service.updateAccount(8L, r));
        r.setCurrentPassword("bad-old");
        assertThrows(IllegalArgumentException.class, () -> service.updateAccount(8L, r));
        when(encoder.matches("correct-old", "oldhash")).thenReturn(true);
        r.setCurrentPassword("correct-old");
        when(encoder.encode("Newsecure123")).thenReturn("newhash");
        assertEquals("newhash", service.updateAccount(8L, r).getPassword());
        assertEquals(8L, u.getSessionVersion());
    }
    @Test void profileSettingsDistinguishUnsetClearAndPositiveValues() {
        User u = existing();
        var r = new UpdateAccountRequest();r.setDefaultBudget(230);
        r.setProfilePicture("/uploads/photo.png");r.setTimezone("Australia/Sydney");
        r.setDefaultCurrency("AUD");r.setAvatarColor("#445566");r.setName("Changed");
        assertSame(u, service.updateAccount(8L, r));
        assertEquals(Integer.valueOf(230), u.getDefaultBudget());
        assertEquals("/uploads/photo.png", u.getProfilePicture());
        assertEquals("Changed", u.getName());
        r.setDefaultBudget(0);r.setProfilePicture(" ");
        service.updateAccount(8L, r);
        assertNull(u.getDefaultBudget());assertNull(u.getProfilePicture());
        r.setDefaultBudget(-5);service.updateAccount(8L, r);
        assertNull(u.getDefaultBudget());
    }
}
