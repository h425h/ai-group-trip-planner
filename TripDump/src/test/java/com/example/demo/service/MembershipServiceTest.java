package com.example.demo.service;

import com.example.demo.model.*;
import com.example.demo.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class MembershipServiceTest {

    @Mock private TripMemberRepository tripMemberRepository;
    @Mock private TripRepository tripRepository;
    @Mock private UserRepository userRepository;
    @Mock private InvitationRepository invitationRepository;
    @Mock private VoteRepository voteRepository;

    @InjectMocks private MembershipService membershipService;

    private Trip trip;
    private User owner;
    private User editor;
    private TripMember ownerMember;
    private TripMember editorMember;

    @BeforeEach
    void setUp() {
        trip = Trip.builder().id(1L).city("Tokyo").title("Tokyo trip").build();
        owner = User.builder().id(1L).name("Owner").email("owner@test.com").build();
        editor = User.builder().id(2L).name("Editor").email("editor@test.com").build();
        ownerMember = TripMember.builder().id(10L).trip(trip).user(owner).role("OWNER").build();
        editorMember = TripMember.builder().id(11L).trip(trip).user(editor).role("EDITOR").build();
    }

    @Test
    void changeRole_shouldUpdateRole() {
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L)).thenReturn(Optional.of(ownerMember));
        when(tripMemberRepository.findByTripIdAndUserId(1L, 2L)).thenReturn(Optional.of(editorMember));
        when(tripMemberRepository.save(any())).thenReturn(editorMember);

        TripMember result = membershipService.changeRole(1L, 2L, "VIEWER", 1L);

        assertEquals("VIEWER", result.getRole());
    }

    @Test
    void changeRole_shouldThrow_whenTargetRoleIsOwner() {
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L)).thenReturn(Optional.of(ownerMember));

        assertThrows(IllegalArgumentException.class, () ->
                membershipService.changeRole(1L, 2L, "OWNER", 1L));
    }

    @Test
    void changeRole_shouldThrow_whenChangingOwnerRole() {
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L)).thenReturn(Optional.of(ownerMember));
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L)).thenReturn(Optional.of(ownerMember));

        assertThrows(IllegalArgumentException.class, () ->
                membershipService.changeRole(1L, 1L, "EDITOR", 1L));
    }

    @Test
    void changeRole_shouldThrow_whenRequesterNotOwner() {
        when(tripMemberRepository.findByTripIdAndUserId(1L, 2L)).thenReturn(Optional.of(editorMember));

        assertThrows(IllegalStateException.class, () ->
                membershipService.changeRole(1L, 1L, "VIEWER", 2L));
    }

    @Test
    void removeMember_shouldDelete() {
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L)).thenReturn(Optional.of(ownerMember));
        when(tripMemberRepository.findByTripIdAndUserId(1L, 2L)).thenReturn(Optional.of(editorMember));

        membershipService.removeMember(1L, 2L, 1L);

        verify(voteRepository).deleteByUserIdAndTripId(2L, 1L);
        verify(tripMemberRepository).delete(editorMember);
    }

    @Test
    void removeMember_shouldThrow_whenOwnerRemovesSelf() {
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L)).thenReturn(Optional.of(ownerMember));

        assertThrows(IllegalArgumentException.class, () ->
                membershipService.removeMember(1L, 1L, 1L));
    }

    @Test
    void transferOwnership_shouldSwapRoles() {
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L)).thenReturn(Optional.of(ownerMember));
        when(tripMemberRepository.findByTripIdAndUserId(1L, 2L)).thenReturn(Optional.of(editorMember));

        membershipService.transferOwnership(1L, 2L, 1L);

        assertEquals("EDITOR", ownerMember.getRole());
        assertEquals("OWNER", editorMember.getRole());
        verify(tripMemberRepository, times(2)).save(any());
    }

    @Test
    void transferOwnership_shouldThrow_whenNewOwnerNotMember() {
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L)).thenReturn(Optional.of(ownerMember));
        when(tripMemberRepository.findByTripIdAndUserId(1L, 999L)).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class, () ->
                membershipService.transferOwnership(1L, 999L, 1L));
    }

    @Test
    void leaveTrip_shouldDelete() {
        when(tripMemberRepository.findByTripIdAndUserId(1L, 2L)).thenReturn(Optional.of(editorMember));

        membershipService.leaveTrip(1L, 2L);

        verify(voteRepository).deleteByUserIdAndTripId(2L, 1L);
        verify(tripMemberRepository).delete(editorMember);
    }

    @Test
    void leaveTrip_shouldThrow_whenOwner() {
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L)).thenReturn(Optional.of(ownerMember));

        assertThrows(IllegalArgumentException.class, () ->
                membershipService.leaveTrip(1L, 1L));
    }

    @Test
    void leaveTrip_shouldThrow_whenNotMember() {
        when(tripMemberRepository.findByTripIdAndUserId(1L, 999L)).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class, () ->
                membershipService.leaveTrip(1L, 999L));
    }

    @Test
    void revokeInvitation_shouldDelete() {
        Invitation inv = Invitation.builder().id(5L).trip(trip).email("someone@test.com").build();
        when(invitationRepository.findById(5L)).thenReturn(Optional.of(inv));
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L)).thenReturn(Optional.of(ownerMember));

        Invitation result = membershipService.revokeInvitation(5L, 1L);

        assertEquals(5L, result.getId());
        verify(invitationRepository).delete(inv);
    }

    @Test
    void revokeInvitation_shouldThrow_whenNotOwner() {
        Invitation inv = Invitation.builder().id(5L).trip(trip).email("someone@test.com").build();
        when(invitationRepository.findById(5L)).thenReturn(Optional.of(inv));
        when(tripMemberRepository.findByTripIdAndUserId(1L, 2L)).thenReturn(Optional.of(editorMember));

        assertThrows(IllegalStateException.class, () ->
                membershipService.revokeInvitation(5L, 2L));
    }

    @Test
    void revokeInvitation_shouldThrow_whenInvitationNotFound() {
        when(invitationRepository.findById(999L)).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class, () ->
                membershipService.revokeInvitation(999L, 1L));
    }
}
