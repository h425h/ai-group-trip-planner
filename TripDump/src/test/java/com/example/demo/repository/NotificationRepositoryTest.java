package com.example.demo.repository;

import com.example.demo.model.Notification;
import com.example.demo.model.Trip;
import com.example.demo.model.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
class NotificationRepositoryTest {

    @Autowired private TestEntityManager em;
    @Autowired private NotificationRepository notificationRepository;

    private User createUser(String name, String email) {
        return em.persistAndFlush(User.builder()
                .name(name).email(email).password("hash").build());
    }

    private Notification createNotification(User user, String type, String message, boolean read) {
        return em.persistAndFlush(Notification.builder()
                .user(user).type(type).message(message).read(read).build());
    }

    @Test
    void findByUserIdOrderByCreatedAtDesc_shouldReturnUserNotifications() {
        User alice = createUser("Alice", "alice@test.com");
        User bob = createUser("Bob", "bob@test.com");
        createNotification(alice, "INVITE", "You were invited", false);
        createNotification(alice, "CHAT", "New message", false);
        createNotification(bob, "INVITE", "Bob invited", false);

        List<Notification> result = notificationRepository.findByUserIdOrderByCreatedAtDesc(alice.getId());
        assertEquals(2, result.size());
    }

    @Test
    void findByUserIdAndReadFalseOrderByCreatedAtDesc_shouldReturnOnlyUnread() {
        User alice = createUser("Alice", "alice@test.com");
        createNotification(alice, "INVITE", "Unread", false);
        createNotification(alice, "CHAT", "Read", true);

        List<Notification> result = notificationRepository.findByUserIdAndReadFalseOrderByCreatedAtDesc(alice.getId());
        assertEquals(1, result.size());
        assertEquals("Unread", result.get(0).getMessage());
    }

    @Test
    void countByUserIdAndReadFalse_shouldCountUnread() {
        User alice = createUser("Alice", "alice@test.com");
        createNotification(alice, "INVITE", "One", false);
        createNotification(alice, "CHAT", "Two", false);
        createNotification(alice, "CHAT", "Read one", true);

        assertEquals(2, notificationRepository.countByUserIdAndReadFalse(alice.getId()));
    }

    @Test
    void markAllRead_shouldMarkAllNotificationsAsRead() {
        User alice = createUser("Alice", "alice@test.com");
        createNotification(alice, "INVITE", "One", false);
        createNotification(alice, "CHAT", "Two", false);

        notificationRepository.markAllRead(alice.getId());
        em.flush();
        em.clear();

        assertEquals(0, notificationRepository.countByUserIdAndReadFalse(alice.getId()));
    }

    @Test
    void deleteByUserId_shouldRemoveAllForUser() {
        User alice = createUser("Alice", "alice@test.com");
        User bob = createUser("Bob", "bob@test.com");
        createNotification(alice, "INVITE", "Alice notif", false);
        createNotification(bob, "INVITE", "Bob notif", false);

        notificationRepository.deleteByUserId(alice.getId());
        em.flush();

        assertTrue(notificationRepository.findByUserIdOrderByCreatedAtDesc(alice.getId()).isEmpty());
        assertEquals(1, notificationRepository.findByUserIdOrderByCreatedAtDesc(bob.getId()).size());
    }
}
