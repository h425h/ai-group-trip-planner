package com.example.demo.service;

import com.example.demo.model.*;
import com.example.demo.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

@Service
@RequiredArgsConstructor
public class MembershipService {

    private final TripMemberRepository tripMemberRepository;
    private final TripRepository tripRepository;
    private final UserRepository userRepository;
    private final InvitationRepository invitationRepository;
    private final VoteRepository voteRepository;

    @Transactional
    public TripMember changeRole(Long tripId, Long targetUserId, String newRole, Long requesterId) {
        assertOwner(tripId, requesterId);
        if ("OWNER".equals(newRole)) {
            throw new IllegalArgumentException("Use transfer ownership instead");
        }
        TripMember member = tripMemberRepository.findByTripIdAndUserId(tripId, targetUserId)
                .orElseThrow(() -> new IllegalArgumentException("Member not found"));
        if ("OWNER".equals(member.getRole())) {
            throw new IllegalArgumentException("Cannot change the owner's role");
        }
        member.setRole(newRole);
        return tripMemberRepository.save(member);
    }

    @Transactional
    public void removeMember(Long tripId, Long targetUserId, Long requesterId) {
        assertOwner(tripId, requesterId);
        if (targetUserId.equals(requesterId)) {
            throw new IllegalArgumentException("Owner cannot remove themselves; transfer ownership first");
        }
        TripMember member = tripMemberRepository.findByTripIdAndUserId(tripId, targetUserId)
                .orElseThrow(() -> new IllegalArgumentException("Member not found"));
        voteRepository.deleteByUserIdAndTripId(targetUserId, tripId);
        tripMemberRepository.delete(member);
    }

    @Transactional
    public void transferOwnership(Long tripId, Long newOwnerId, Long currentOwnerId) {
        TripMember current = assertOwner(tripId, currentOwnerId);
        TripMember newOwner = tripMemberRepository.findByTripIdAndUserId(tripId, newOwnerId)
                .orElseThrow(() -> new IllegalArgumentException("New owner must be a member"));
        current.setRole("EDITOR");
        newOwner.setRole("OWNER");
        tripMemberRepository.save(current);
        tripMemberRepository.save(newOwner);
    }

    @Transactional
    public void leaveTrip(Long tripId, Long userId) {
        TripMember member = tripMemberRepository.findByTripIdAndUserId(tripId, userId)
                .orElseThrow(() -> new IllegalArgumentException("Not a member"));
        if ("OWNER".equals(member.getRole())) {
            throw new IllegalArgumentException("Owner must transfer ownership before leaving");
        }
        voteRepository.deleteByUserIdAndTripId(userId, tripId);
        tripMemberRepository.delete(member);
    }

    @Transactional
    public Invitation revokeInvitation(Long invitationId, Long requesterId) {
        Invitation inv = invitationRepository.findById(invitationId)
                .orElseThrow(() -> new IllegalArgumentException("Invitation not found"));
        assertOwner(inv.getTrip().getId(), requesterId);
        invitationRepository.delete(inv);
        return inv;
    }

    private TripMember assertOwner(Long tripId, Long userId) {
        TripMember member = tripMemberRepository.findByTripIdAndUserId(tripId, userId)
                .orElseThrow(() -> new IllegalStateException("Not a member of this trip"));
        if (!"OWNER".equals(member.getRole())) {
            throw new IllegalStateException("Only the trip owner can perform this action");
        }
        return member;
    }
}
