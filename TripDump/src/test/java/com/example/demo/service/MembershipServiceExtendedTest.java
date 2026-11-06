package com.example.demo.service;

import com.example.demo.model.*;
import com.example.demo.repository.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MembershipServiceExtendedTest {
    @Mock TripMemberRepository members;
    @Mock TripRepository trips;
    @Mock UserRepository users;
    @Mock InvitationRepository invitations;
    @Mock VoteRepository votes;
    @InjectMocks MembershipService service;

    private TripMember owner() { return TripMember.builder().role("OWNER").user(User.builder().id(1L).build()).build(); }
    private TripMember editor() { return TripMember.builder().role("EDITOR").user(User.builder().id(2L).build()).build(); }
    private void ownerExists() { when(members.findByTripIdAndUserId(5L, 1L)).thenReturn(Optional.of(owner())); }

    @Test void onlyOwnerCanChangeRoles() {
        assertThrows(IllegalStateException.class, () -> service.changeRole(5L, 2L, "VIEWER", 1L));
        when(members.findByTripIdAndUserId(5L, 2L)).thenReturn(Optional.of(editor()));
        assertThrows(IllegalStateException.class, () -> service.changeRole(5L, 2L, "VIEWER", 2L));
    }
    @Test void ownerCanChangeEditorIntoViewer() {
        ownerExists();
        TripMember member = editor();
        when(members.findByTripIdAndUserId(5L, 2L)).thenReturn(Optional.of(member));
        when(members.save(member)).thenReturn(member);
        assertSame(member, service.changeRole(5L, 2L, "VIEWER", 1L));
        assertEquals("VIEWER", member.getRole());
    }
    @Test void changingRoleToOwnerRequiresTransfer() {
        ownerExists();
        assertThrows(IllegalArgumentException.class, () -> service.changeRole(5L, 2L, "OWNER", 1L));
    }
    @Test void changingOwnersRoleIsRejected() {
        ownerExists();
        when(members.findByTripIdAndUserId(5L, 2L)).thenReturn(Optional.of(owner()));
        assertThrows(IllegalArgumentException.class, () -> service.changeRole(5L, 2L, "VIEWER", 1L));
    }
    @Test void ownerCanRemoveAnotherMemberAndVotes() {
        ownerExists();
        TripMember member = editor();
        when(members.findByTripIdAndUserId(5L, 2L)).thenReturn(Optional.of(member));
        service.removeMember(5L, 2L, 1L);
        verify(votes).deleteByUserIdAndTripId(2L, 5L);
        verify(members).delete(member);
    }
    @Test void ownerCannotRemoveSelf() {
        ownerExists();
        assertThrows(IllegalArgumentException.class, () -> service.removeMember(5L, 1L, 1L));
        verify(members, never()).delete(any());
    }
    @Test void ownerCanTransferOwnershipToExistingMember() {
        ownerExists();
        TripMember newOwner = editor();
        when(members.findByTripIdAndUserId(5L, 2L)).thenReturn(Optional.of(newOwner));
        service.transferOwnership(5L, 2L, 1L);
        assertEquals("OWNER", newOwner.getRole());
        verify(members, times(2)).save(any());
    }
    @Test void ownershipCannotBeTransferredToOutsider() {
        ownerExists();
        assertThrows(IllegalArgumentException.class, () -> service.transferOwnership(5L, 3L, 1L));
    }
    @Test void editorMayLeaveButOwnerCannot() {
        when(members.findByTripIdAndUserId(5L, 2L)).thenReturn(Optional.of(editor()));
        service.leaveTrip(5L, 2L);
        verify(votes).deleteByUserIdAndTripId(2L, 5L);
        verify(members).delete(any());
        when(members.findByTripIdAndUserId(5L, 1L)).thenReturn(Optional.of(owner()));
        assertThrows(IllegalArgumentException.class, () -> service.leaveTrip(5L, 1L));
    }
    @Test void ownerMayRevokeAnInvitation() {
        ownerExists();
        Invitation invite = Invitation.builder().id(9L).trip(Trip.builder().id(5L).build()).build();
        when(invitations.findById(9L)).thenReturn(Optional.of(invite));
        assertSame(invite, service.revokeInvitation(9L, 1L));
        verify(invitations).delete(invite);
    }
}
