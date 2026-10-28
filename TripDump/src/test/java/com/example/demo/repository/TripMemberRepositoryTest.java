package com.example.demo.repository;

import com.example.demo.model.Trip;
import com.example.demo.model.TripMember;
import com.example.demo.model.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
class TripMemberRepositoryTest {

    @Autowired private TestEntityManager em;
    @Autowired private TripMemberRepository tripMemberRepository;

    private User createUser(String name, String email) {
        return em.persistAndFlush(User.builder()
                .name(name).email(email).password("hash").build());
    }

    private Trip createTrip(String city) {
        return em.persistAndFlush(Trip.builder().city(city).title(city + " trip").build());
    }

    @Test
    void findByTripIdAndUserId_shouldFindMember() {
        User alice = createUser("Alice", "alice@test.com");
        Trip trip = createTrip("Tokyo");
        em.persistAndFlush(TripMember.builder().trip(trip).user(alice).role("OWNER").build());

        Optional<TripMember> found = tripMemberRepository.findByTripIdAndUserId(trip.getId(), alice.getId());

        assertTrue(found.isPresent());
        assertEquals("OWNER", found.get().getRole());
    }

    @Test
    void findByTripIdAndUserId_shouldReturnEmpty_whenNotMember() {
        User alice = createUser("Alice", "alice@test.com");
        Trip trip = createTrip("Tokyo");

        Optional<TripMember> found = tripMemberRepository.findByTripIdAndUserId(trip.getId(), alice.getId());

        assertTrue(found.isEmpty());
    }

    @Test
    void findByTripId_shouldReturnAllMembers() {
        User alice = createUser("Alice", "alice@test.com");
        User bob = createUser("Bob", "bob@test.com");
        Trip trip = createTrip("Tokyo");

        em.persistAndFlush(TripMember.builder().trip(trip).user(alice).role("OWNER").build());
        em.persistAndFlush(TripMember.builder().trip(trip).user(bob).role("EDITOR").build());

        List<TripMember> members = tripMemberRepository.findByTripId(trip.getId());

        assertEquals(2, members.size());
    }

    @Test
    void existsByTripIdAndUserId_shouldReturnTrue_whenMember() {
        User alice = createUser("Alice", "alice@test.com");
        Trip trip = createTrip("Tokyo");
        em.persistAndFlush(TripMember.builder().trip(trip).user(alice).role("OWNER").build());

        assertTrue(tripMemberRepository.existsByTripIdAndUserId(trip.getId(), alice.getId()));
    }

    @Test
    void existsByTripIdAndUserId_shouldReturnFalse_whenNotMember() {
        User alice = createUser("Alice", "alice@test.com");
        Trip trip = createTrip("Tokyo");

        assertFalse(tripMemberRepository.existsByTripIdAndUserId(trip.getId(), alice.getId()));
    }

    @Test
    void uniqueConstraint_shouldPreventDuplicateMembership() {
        User alice = createUser("Alice", "alice@test.com");
        Trip trip = createTrip("Tokyo");

        em.persistAndFlush(TripMember.builder().trip(trip).user(alice).role("OWNER").build());

        assertThrows(Exception.class, () -> {
            em.persistAndFlush(TripMember.builder().trip(trip).user(alice).role("EDITOR").build());
        });
    }
}
