package com.example.demo.service;

import com.example.demo.model.*;
import com.example.demo.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

@Service
@RequiredArgsConstructor
public class VoteService {

    private final VoteRepository voteRepository;
    private final ItineraryStopRepository itineraryStopRepository;
    private final UserRepository userRepository;
    private final TripMemberRepository tripMemberRepository;

    @Transactional
    public boolean toggleVote(Long itemId, Long userId) {
        ItineraryStop item = itineraryStopRepository.findById(itemId)
                .orElseThrow(() -> new IllegalArgumentException("Item not found"));
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));

        TripMember member = tripMemberRepository.findByTripIdAndUserId(item.getTrip().getId(), userId)
                .orElseThrow(() -> new IllegalStateException("Not a member of this trip"));
        if ("VIEWER".equals(member.getRole())) {
            throw new IllegalStateException("Viewers cannot vote");
        }

        var existing = voteRepository.findByItemIdAndUserId(itemId, userId);
        if (existing.isPresent()) {
            voteRepository.delete(existing.get());
            return false;
        }
        try {
            voteRepository.save(Vote.builder().item(item).user(user).build());
        } catch (DataIntegrityViolationException e) {
            return true;
        }
        return true;
    }

    public int getVoteCount(Long itemId) {
        return voteRepository.countByItemId(itemId);
    }

    public void populateVoteData(List<ItineraryStop> stops, Long userId) {
        if (stops.isEmpty()) return;
        List<Long> ids = stops.stream().map(ItineraryStop::getId).toList();
        List<Vote> allVotes = voteRepository.findByItemIdIn(ids);
        for (ItineraryStop stop : stops) {
            stop.setVoteCount((int) allVotes.stream().filter(v -> v.getItem().getId().equals(stop.getId())).count());
            stop.setVotedByCurrentUser(allVotes.stream().anyMatch(v -> v.getItem().getId().equals(stop.getId()) && v.getUser().getId().equals(userId)));
        }
    }
}
