package com.example.demo.repository;

import com.example.demo.model.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
class VoteRepositoryTest {

    @Autowired private TestEntityManager em;
    @Autowired private VoteRepository voteRepository;

    private User createUser(String name, String email) {
        return em.persistAndFlush(User.builder()
                .name(name).email(email).password("hash").build());
    }

    @Test
    void findByItemIdAndUserId_shouldFindVote() {
        User alice = createUser("Alice", "alice@test.com");
        Trip trip = em.persistAndFlush(Trip.builder().city("Tokyo").title("Trip").build());
        ItineraryStop stop = em.persistAndFlush(ItineraryStop.builder()
                .trip(trip).dayNumber(1).orderIndex(0).name("Activity").build());
        Vote vote = em.persistAndFlush(Vote.builder().item(stop).user(alice).build());

        Optional<Vote> found = voteRepository.findByItemIdAndUserId(stop.getId(), alice.getId());

        assertTrue(found.isPresent());
        assertEquals(vote.getId(), found.get().getId());
    }

    @Test
    void findByItemIdAndUserId_shouldReturnEmpty_whenNoVote() {
        User alice = createUser("Alice", "alice@test.com");
        Trip trip = em.persistAndFlush(Trip.builder().city("Tokyo").title("Trip").build());
        ItineraryStop stop = em.persistAndFlush(ItineraryStop.builder()
                .trip(trip).dayNumber(1).orderIndex(0).name("Activity").build());

        Optional<Vote> found = voteRepository.findByItemIdAndUserId(stop.getId(), alice.getId());

        assertTrue(found.isEmpty());
    }

    @Test
    void countByItemId_shouldReturnCorrectCount() {
        User alice = createUser("Alice", "alice@test.com");
        User bob = createUser("Bob", "bob@test.com");
        Trip trip = em.persistAndFlush(Trip.builder().city("Tokyo").title("Trip").build());
        ItineraryStop stop = em.persistAndFlush(ItineraryStop.builder()
                .trip(trip).dayNumber(1).orderIndex(0).name("Activity").build());

        em.persistAndFlush(Vote.builder().item(stop).user(alice).build());
        em.persistAndFlush(Vote.builder().item(stop).user(bob).build());

        assertEquals(2, voteRepository.countByItemId(stop.getId()));
    }

    @Test
    void uniqueConstraint_shouldPreventDuplicateVotes() {
        User alice = createUser("Alice", "alice@test.com");
        Trip trip = em.persistAndFlush(Trip.builder().city("Tokyo").title("Trip").build());
        ItineraryStop stop = em.persistAndFlush(ItineraryStop.builder()
                .trip(trip).dayNumber(1).orderIndex(0).name("Activity").build());

        em.persistAndFlush(Vote.builder().item(stop).user(alice).build());

        assertThrows(Exception.class, () -> {
            em.persistAndFlush(Vote.builder().item(stop).user(alice).build());
        });
    }

    @Test
    void deleteByItemId_shouldRemoveAllVotesForItem() {
        User alice = createUser("Alice", "alice@test.com");
        User bob = createUser("Bob", "bob@test.com");
        Trip trip = em.persistAndFlush(Trip.builder().city("Tokyo").title("Trip").build());
        ItineraryStop stop = em.persistAndFlush(ItineraryStop.builder()
                .trip(trip).dayNumber(1).orderIndex(0).name("Activity").build());

        em.persistAndFlush(Vote.builder().item(stop).user(alice).build());
        em.persistAndFlush(Vote.builder().item(stop).user(bob).build());

        voteRepository.deleteByItemId(stop.getId());
        em.flush();

        assertEquals(0, voteRepository.countByItemId(stop.getId()));
    }
}
