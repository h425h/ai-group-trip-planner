package com.example.demo.service;

import com.example.demo.model.*;
import com.example.demo.repository.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class VoteServiceExtendedTest {
    @Mock VoteRepository votes;
    @Mock ItineraryStopRepository stops;
    @Mock UserRepository users;
    @InjectMocks VoteService service;

    @Test void votingCreatesVoteThenTogglesItOff() {
        ItineraryStop stop = ItineraryStop.builder().id(7L).build();
        User user = User.builder().id(3L).build();
        when(stops.findById(7L)).thenReturn(Optional.of(stop));
        when(users.findById(3L)).thenReturn(Optional.of(user));
        assertTrue(service.toggleVote(7L, 3L));
        verify(votes).save(argThat(v -> v.getItem() == stop && v.getUser() == user));
        Vote existing = Vote.builder().item(stop).user(user).build();
        when(votes.findByItemIdAndUserId(7L, 3L)).thenReturn(Optional.of(existing));
        assertFalse(service.toggleVote(7L, 3L));
        verify(votes).delete(existing);
    }
    @Test void invalidVoteRequiresExistingStopAndUser() {
        assertThrows(IllegalArgumentException.class, () -> service.toggleVote(7L, 3L));
        when(stops.findById(7L)).thenReturn(Optional.of(ItineraryStop.builder().id(7L).build()));
        assertThrows(IllegalArgumentException.class, () -> service.toggleVote(7L, 3L));
    }
    @Test void aggregatesVoteCountsAndCurrentUserFlag() {
        ItineraryStop a = ItineraryStop.builder().id(7L).build();
        ItineraryStop b = ItineraryStop.builder().id(8L).build();
        Vote v1 = Vote.builder().item(a).user(User.builder().id(3L).build()).build();
        Vote v2 = Vote.builder().item(a).user(User.builder().id(4L).build()).build();
        when(votes.findByItemIdIn(List.of(7L, 8L))).thenReturn(List.of(v1, v2));
        service.populateVoteData(List.of(a, b), 3L);
        assertEquals(2, a.getVoteCount());
        assertTrue(a.isVotedByCurrentUser());
        assertEquals(0, b.getVoteCount());
        assertFalse(b.isVotedByCurrentUser());
        service.populateVoteData(List.of(), 3L);
        verify(votes).findByItemIdIn(List.of(7L, 8L));
    }
    @Test void returnsRepositoryVoteCount() {
        when(votes.countByItemId(7L)).thenReturn(5);
        assertEquals(5, service.getVoteCount(7L));
    }
}
