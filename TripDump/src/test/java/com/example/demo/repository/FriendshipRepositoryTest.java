package com.example.demo.repository;

import com.example.demo.model.Friendship;
import com.example.demo.model.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
class FriendshipRepositoryTest {

    @Autowired private TestEntityManager em;
    @Autowired private FriendshipRepository friendshipRepository;

    private User createUser(String name, String email) {
        return em.persistAndFlush(User.builder()
                .name(name).email(email).password("hash").build());
    }

    @Test
    void findAcceptedFriendships_shouldReturnAcceptedAsSender() {
        User alice = createUser("Alice", "alice@test.com");
        User bob = createUser("Bob", "bob@test.com");
        em.persistAndFlush(Friendship.builder().sender(alice).receiver(bob).status("ACCEPTED").build());

        List<Friendship> result = friendshipRepository.findAcceptedFriendships(alice.getId());
        assertEquals(1, result.size());
    }

    @Test
    void findAcceptedFriendships_shouldReturnAcceptedAsReceiver() {
        User alice = createUser("Alice", "alice@test.com");
        User bob = createUser("Bob", "bob@test.com");
        em.persistAndFlush(Friendship.builder().sender(bob).receiver(alice).status("ACCEPTED").build());

        List<Friendship> result = friendshipRepository.findAcceptedFriendships(alice.getId());
        assertEquals(1, result.size());
    }

    @Test
    void findAcceptedFriendships_shouldNotReturnPending() {
        User alice = createUser("Alice", "alice@test.com");
        User bob = createUser("Bob", "bob@test.com");
        em.persistAndFlush(Friendship.builder().sender(alice).receiver(bob).status("PENDING").build());

        List<Friendship> result = friendshipRepository.findAcceptedFriendships(alice.getId());
        assertTrue(result.isEmpty());
    }

    @Test
    void findPendingReceived_shouldReturnPendingWhereReceiver() {
        User alice = createUser("Alice", "alice@test.com");
        User bob = createUser("Bob", "bob@test.com");
        em.persistAndFlush(Friendship.builder().sender(bob).receiver(alice).status("PENDING").build());

        List<Friendship> result = friendshipRepository.findPendingReceived(alice.getId());
        assertEquals(1, result.size());
    }

    @Test
    void findPendingReceived_shouldNotReturnWhereSender() {
        User alice = createUser("Alice", "alice@test.com");
        User bob = createUser("Bob", "bob@test.com");
        em.persistAndFlush(Friendship.builder().sender(alice).receiver(bob).status("PENDING").build());

        List<Friendship> result = friendshipRepository.findPendingReceived(alice.getId());
        assertTrue(result.isEmpty());
    }

    @Test
    void findPendingSent_shouldReturnPendingWhereSender() {
        User alice = createUser("Alice", "alice@test.com");
        User bob = createUser("Bob", "bob@test.com");
        em.persistAndFlush(Friendship.builder().sender(alice).receiver(bob).status("PENDING").build());

        List<Friendship> result = friendshipRepository.findPendingSent(alice.getId());
        assertEquals(1, result.size());
    }

    @Test
    void findBetween_shouldFindInEitherDirection() {
        User alice = createUser("Alice", "alice@test.com");
        User bob = createUser("Bob", "bob@test.com");
        em.persistAndFlush(Friendship.builder().sender(alice).receiver(bob).status("PENDING").build());

        assertTrue(friendshipRepository.findBetween(alice.getId(), bob.getId()).isPresent());
        assertTrue(friendshipRepository.findBetween(bob.getId(), alice.getId()).isPresent());
    }

    @Test
    void findBetween_shouldReturnEmpty_whenNoFriendship() {
        User alice = createUser("Alice", "alice@test.com");
        User bob = createUser("Bob", "bob@test.com");

        Optional<Friendship> result = friendshipRepository.findBetween(alice.getId(), bob.getId());
        assertTrue(result.isEmpty());
    }
}
