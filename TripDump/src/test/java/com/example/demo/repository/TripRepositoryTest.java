package com.example.demo.repository;

import com.example.demo.model.Trip;
import com.example.demo.model.TripMember;
import com.example.demo.model.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
class TripRepositoryTest {

    @Autowired private TestEntityManager em;
    @Autowired private TripRepository tripRepository;

    private User createUser(String name, String email) {
        return em.persistAndFlush(User.builder()
                .name(name).email(email).password("hash").build());
    }

    private Trip createTrip(String city) {
        return em.persistAndFlush(Trip.builder().city(city).title(city + " trip").build());
    }

    @Test
    void findTripsByUserId_shouldReturnOnlyMemberTrips() {
        User alice = createUser("Alice", "alice@test.com");
        User bob = createUser("Bob", "bob@test.com");
        Trip t1 = createTrip("Tokyo");
        Trip t2 = createTrip("Paris");
        Trip t3 = createTrip("London");

        em.persistAndFlush(TripMember.builder().trip(t1).user(alice).role("OWNER").build());
        em.persistAndFlush(TripMember.builder().trip(t2).user(alice).role("EDITOR").build());
        em.persistAndFlush(TripMember.builder().trip(t3).user(bob).role("OWNER").build());

        List<Trip> aliceTrips = tripRepository.findTripsByUserId(alice.getId());
        List<Trip> bobTrips = tripRepository.findTripsByUserId(bob.getId());

        assertEquals(2, aliceTrips.size());
        assertEquals(1, bobTrips.size());
        assertEquals("London", bobTrips.get(0).getCity());
    }

    @Test
    void findTripsByUserId_shouldReturnEmpty_whenNoMemberships() {
        User alice = createUser("Alice", "alice@test.com");
        createTrip("Tokyo");

        List<Trip> result = tripRepository.findTripsByUserId(alice.getId());

        assertTrue(result.isEmpty());
    }
}
