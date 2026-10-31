package com.example.demo.service;

import com.example.demo.model.*;
import com.example.demo.repository.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import java.util.List;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

@ExtendWith(MockitoExtension.class)
class InvitationValidationTest {
    @Mock TripRepository trips;
    @Mock TripMemberRepository members;
    @Mock InvitationRepository invitations;
    @Mock UserRepository users;
    @InjectMocks TripService service;

    @Test void rejectsRandomNonEmailBeforeAnyWrite() {
        assertThrows(IllegalArgumentException.class, () -> service.inviteFriend(4L, 1L, "hudhquhd", "EDITOR"));
        verifyNoInteractions(trips, members, invitations, users);
    }
    @Test void acceptsWellFormedAddressWithoutRegisteredAccount() {
        Trip trip = Trip.builder().id(4L).city("Tokyo").title("Tokyo").build();
        User owner = User.builder().id(1L).name("Owner").email("owner@example.com").build();
        when(trips.findById(4L)).thenReturn(Optional.of(trip));
        when(members.findByTripIdAndUserId(4L, 1L))
                .thenReturn(Optional.of(TripMember.builder().role("OWNER").user(owner).trip(trip).build()));
        when(members.findByTripId(4L)).thenReturn(List.of());
        when(invitations.findByTripId(4L)).thenReturn(List.of());
        when(users.findById(1L)).thenReturn(Optional.of(owner));
        when(invitations.save(any())).thenAnswer(i -> i.getArgument(0));
        Invitation saved = service.inviteFriend(4L, 1L, " NewPerson@Example.com ", "VIEWER");
        assertEquals("newperson@example.com", saved.getEmail());
        assertEquals("VIEWER", saved.getRole());
    }
    @Test void editorsCannotInviteDespiteBeingMembers() {
        Trip trip = Trip.builder().id(4L).city("Tokyo").title("Tokyo").build();
        when(trips.findById(4L)).thenReturn(Optional.of(trip));
        when(members.findByTripIdAndUserId(4L, 2L))
                .thenReturn(Optional.of(TripMember.builder().role("EDITOR").trip(trip).build()));
        assertThrows(IllegalStateException.class,
                () -> service.inviteFriend(4L, 2L, "friend@example.com", "EDITOR"));
        verify(invitations, never()).save(any());
    }
    @Test void rejectsDuplicatePendingInvitation() {
        Trip trip = Trip.builder().id(4L).city("Tokyo").title("Tokyo").build();
        User owner = User.builder().id(1L).name("Owner").email("owner@example.com").build();
        when(trips.findById(4L)).thenReturn(Optional.of(trip));
        when(members.findByTripIdAndUserId(4L, 1L))
                .thenReturn(Optional.of(TripMember.builder().role("OWNER").user(owner).trip(trip).build()));
        when(members.findByTripId(4L)).thenReturn(List.of());
        when(invitations.findByTripId(4L)).thenReturn(List.of(Invitation.builder()
                .email("friend@example.com").status("PENDING").build()));
        assertThrows(IllegalArgumentException.class,
                () -> service.inviteFriend(4L, 1L, "FRIEND@example.com", "EDITOR"));
        verify(invitations, never()).save(any());
    }
}
