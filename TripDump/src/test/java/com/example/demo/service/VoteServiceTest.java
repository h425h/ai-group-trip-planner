package com.example.demo.service;

import com.example.demo.model.*;
import com.example.demo.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class VoteServiceTest {

    @Mock private VoteRepository voteRepository;
    @Mock private ItineraryStopRepository itineraryStopRepository;
    @Mock private UserRepository userRepository;
    @Mock private TripMemberRepository tripMemberRepository;

    @InjectMocks private VoteService voteService;

    private User user;
    private Trip trip;
    private ItineraryStop stop;
    private TripMember member;

    @BeforeEach
    void setUp() {
        user = User.builder().id(1L).name("Alice").email("alice@test.com").build();
        trip = Trip.builder().id(10L).city("Sydney").title("Sydney trip").build();
        stop = ItineraryStop.builder().id(100L).trip(trip).name("Opera House").build();
        member = TripMember.builder().id(50L).trip(trip).user(user).role("EDITOR").build();
    }

    @Test
    void toggleVote_shouldCreateVote_whenNotExisting() {
        when(itineraryStopRepository.findById(100L)).thenReturn(Optional.of(stop));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(tripMemberRepository.findByTripIdAndUserId(10L, 1L)).thenReturn(Optional.of(member));
        when(voteRepository.findByItemIdAndUserId(100L, 1L)).thenReturn(Optional.empty());

        boolean result = voteService.toggleVote(100L, 1L);

        assertTrue(result);
        verify(voteRepository).save(any(Vote.class));
    }

    @Test
    void toggleVote_shouldDeleteVote_whenExisting() {
        Vote existing = Vote.builder().id(200L).item(stop).user(user).build();
        when(itineraryStopRepository.findById(100L)).thenReturn(Optional.of(stop));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(tripMemberRepository.findByTripIdAndUserId(10L, 1L)).thenReturn(Optional.of(member));
        when(voteRepository.findByItemIdAndUserId(100L, 1L)).thenReturn(Optional.of(existing));

        boolean result = voteService.toggleVote(100L, 1L);

        assertFalse(result);
        verify(voteRepository).delete(existing);
        verify(voteRepository, never()).save(any());
    }

    @Test
    void toggleVote_shouldThrow_whenItemNotFound() {
        when(itineraryStopRepository.findById(999L)).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class, () -> voteService.toggleVote(999L, 1L));
    }

    @Test
    void toggleVote_shouldThrow_whenUserNotFound() {
        when(itineraryStopRepository.findById(100L)).thenReturn(Optional.of(stop));
        when(userRepository.findById(999L)).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class, () -> voteService.toggleVote(100L, 999L));
    }

    @Test
    void toggleVote_shouldThrow_whenNotMember() {
        when(itineraryStopRepository.findById(100L)).thenReturn(Optional.of(stop));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(tripMemberRepository.findByTripIdAndUserId(10L, 1L)).thenReturn(Optional.empty());

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> voteService.toggleVote(100L, 1L));
        assertTrue(ex.getMessage().contains("Not a member"));
    }

    @Test
    void toggleVote_shouldThrow_whenViewer() {
        TripMember viewer = TripMember.builder().id(51L).trip(trip).user(user).role("VIEWER").build();
        when(itineraryStopRepository.findById(100L)).thenReturn(Optional.of(stop));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(tripMemberRepository.findByTripIdAndUserId(10L, 1L)).thenReturn(Optional.of(viewer));

        IllegalStateException ex = assertThrows(IllegalStateException.class,
                () -> voteService.toggleVote(100L, 1L));
        assertTrue(ex.getMessage().contains("Viewers"));
    }

    @Test
    void toggleVote_shouldHandleRaceCondition() {
        when(itineraryStopRepository.findById(100L)).thenReturn(Optional.of(stop));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(tripMemberRepository.findByTripIdAndUserId(10L, 1L)).thenReturn(Optional.of(member));
        when(voteRepository.findByItemIdAndUserId(100L, 1L)).thenReturn(Optional.empty());
        when(voteRepository.save(any())).thenThrow(new DataIntegrityViolationException("duplicate"));

        boolean result = voteService.toggleVote(100L, 1L);

        assertTrue(result);
    }

    @Test
    void toggleVote_shouldAllowOwner() {
        TripMember owner = TripMember.builder().id(52L).trip(trip).user(user).role("OWNER").build();
        when(itineraryStopRepository.findById(100L)).thenReturn(Optional.of(stop));
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(tripMemberRepository.findByTripIdAndUserId(10L, 1L)).thenReturn(Optional.of(owner));
        when(voteRepository.findByItemIdAndUserId(100L, 1L)).thenReturn(Optional.empty());

        boolean result = voteService.toggleVote(100L, 1L);

        assertTrue(result);
    }

    @Test
    void getVoteCount_shouldReturnCount() {
        when(voteRepository.countByItemId(100L)).thenReturn(5);

        assertEquals(5, voteService.getVoteCount(100L));
    }

    @Test
    void populateVoteData_shouldSetVoteFields() {
        ItineraryStop s1 = ItineraryStop.builder().id(1L).name("A").build();
        ItineraryStop s2 = ItineraryStop.builder().id(2L).name("B").build();
        List<ItineraryStop> stops = List.of(s1, s2);

        Vote v1 = Vote.builder().id(1L).item(s1).user(user).build();
        Vote v2 = Vote.builder().id(2L).item(s1).user(User.builder().id(2L).build()).build();
        when(voteRepository.findByItemIdIn(List.of(1L, 2L))).thenReturn(List.of(v1, v2));

        voteService.populateVoteData(stops, 1L);

        assertEquals(2, s1.getVoteCount());
        assertTrue(s1.isVotedByCurrentUser());
        assertEquals(0, s2.getVoteCount());
        assertFalse(s2.isVotedByCurrentUser());
    }

    @Test
    void populateVoteData_shouldHandleEmptyList() {
        voteService.populateVoteData(List.of(), 1L);
        verify(voteRepository, never()).findByItemIdIn(any());
    }
}
