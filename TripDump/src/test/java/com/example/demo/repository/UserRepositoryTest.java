package com.example.demo.repository;

import com.example.demo.model.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;

import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
class UserRepositoryTest {

    @Autowired private TestEntityManager em;
    @Autowired private UserRepository userRepository;

    private User createUser(String name, String email) {
        return em.persistAndFlush(User.builder()
                .name(name).email(email).password("hash").build());
    }

    @Test
    void findByEmail_shouldFindUser() {
        createUser("Alice", "alice@test.com");

        Optional<User> found = userRepository.findByEmail("alice@test.com");

        assertTrue(found.isPresent());
        assertEquals("Alice", found.get().getName());
    }

    @Test
    void findByEmail_shouldReturnEmpty_whenNotFound() {
        Optional<User> found = userRepository.findByEmail("nobody@test.com");
        assertTrue(found.isEmpty());
    }

    @Test
    void existsByEmail_shouldReturnTrue_whenExists() {
        createUser("Alice", "alice@test.com");
        assertTrue(userRepository.existsByEmail("alice@test.com"));
    }

    @Test
    void existsByEmail_shouldReturnFalse_whenNotExists() {
        assertFalse(userRepository.existsByEmail("nobody@test.com"));
    }

    @Test
    void findByVerificationToken_shouldFindUser() {
        User user = User.builder().name("Alice").email("alice@test.com")
                .password("hash").verificationToken("abc123").build();
        em.persistAndFlush(user);

        Optional<User> found = userRepository.findByVerificationToken("abc123");
        assertTrue(found.isPresent());
        assertEquals("Alice", found.get().getName());
    }

    @Test
    void findByVerificationToken_shouldReturnEmpty_whenNoMatch() {
        Optional<User> found = userRepository.findByVerificationToken("nonexistent");
        assertTrue(found.isEmpty());
    }

    @Test
    void searchByNameOrEmail_shouldMatchName() {
        createUser("Alice Smith", "alice@test.com");
        createUser("Bob Jones", "bob@test.com");

        List<User> results = userRepository.searchByNameOrEmail("alice");
        assertEquals(1, results.size());
        assertEquals("Alice Smith", results.get(0).getName());
    }

    @Test
    void searchByNameOrEmail_shouldMatchEmail() {
        createUser("Alice", "alice@example.com");

        List<User> results = userRepository.searchByNameOrEmail("example");
        assertEquals(1, results.size());
    }

    @Test
    void searchByNameOrEmail_shouldBeCaseInsensitive() {
        createUser("Alice", "alice@test.com");

        List<User> results = userRepository.searchByNameOrEmail("ALICE");
        assertEquals(1, results.size());
    }

    @Test
    void searchByNameOrEmail_shouldReturnEmpty_whenNoMatch() {
        createUser("Alice", "alice@test.com");

        List<User> results = userRepository.searchByNameOrEmail("zzz");
        assertTrue(results.isEmpty());
    }

    @Test
    void uniqueEmail_shouldPreventDuplicates() {
        createUser("Alice", "alice@test.com");

        assertThrows(Exception.class, () ->
                em.persistAndFlush(User.builder().name("Bob").email("alice@test.com").password("hash").build()));
    }
}
