package com.example.demo.repository;

import com.example.demo.model.Invitation;
import com.example.demo.model.Trip;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
class InvitationRepositoryTest {

    @Autowired private TestEntityManager em;
    @Autowired private InvitationRepository invitationRepository;

    private Trip createTrip(String city) {
        return em.persistAndFlush(Trip.builder().city(city).title(city + " trip").build());
    }

    @Test
    void findByTripId_shouldReturnTripInvitations() {
        Trip t1 = createTrip("Tokyo");
        Trip t2 = createTrip("Paris");
        em.persistAndFlush(Invitation.builder().trip(t1).email("a@test.com").build());
        em.persistAndFlush(Invitation.builder().trip(t1).email("b@test.com").build());
        em.persistAndFlush(Invitation.builder().trip(t2).email("c@test.com").build());

        List<Invitation> result = invitationRepository.findByTripId(t1.getId());
        assertEquals(2, result.size());
    }

    @Test
    void findByTripId_shouldReturnEmpty_whenNoInvitations() {
        Trip trip = createTrip("Tokyo");

        List<Invitation> result = invitationRepository.findByTripId(trip.getId());
        assertTrue(result.isEmpty());
    }

    @Test
    void findByEmail_shouldReturnAllInvitationsForEmail() {
        Trip t1 = createTrip("Tokyo");
        Trip t2 = createTrip("Paris");
        em.persistAndFlush(Invitation.builder().trip(t1).email("alice@test.com").build());
        em.persistAndFlush(Invitation.builder().trip(t2).email("alice@test.com").build());
        em.persistAndFlush(Invitation.builder().trip(t1).email("bob@test.com").build());

        List<Invitation> result = invitationRepository.findByEmail("alice@test.com");
        assertEquals(2, result.size());
    }

    @Test
    void findByEmail_shouldReturnEmpty_whenNoMatch() {
        List<Invitation> result = invitationRepository.findByEmail("nobody@test.com");
        assertTrue(result.isEmpty());
    }
}
