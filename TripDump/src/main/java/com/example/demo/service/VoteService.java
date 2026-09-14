package com.example.demo.service;

import com.example.demo.model.*;
import com.example.demo.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

@Service
@RequiredArgsConstructor
public class VoteService {

    private final VoteRepository voteRepository;
    private final ItineraryStopRepository itineraryStopRepository;
    private final UserRepository userRepository;

    @Transactional
    public boolean toggleVote(Long itemId, Long userId) {
        var existing = voteRepository.findByItemIdAndUserId(itemId, userId);
        if (existing.isPresent()) {
            voteRepository.delete(existing.get());
            return false;
        }
        ItineraryStop item = itineraryStopRepository.findById(itemId)
                .orElseThrow(() -> new IllegalArgumentException("Item not found"));
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));
        voteRepository.save(Vote.builder().item(item).user(user).build());
        return true;
    }

    public int getVoteCount(Long itemId) {
        return voteRepository.countByItemId(itemId);
    }

    public boolean hasVoted(Long itemId, Long userId) {
        return voteRepository.existsByItemIdAndUserId(itemId, userId);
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
