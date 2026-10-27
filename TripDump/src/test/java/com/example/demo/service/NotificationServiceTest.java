package com.example.demo.service;

import com.example.demo.model.*;
import com.example.demo.repository.NotificationRepository;
import com.example.demo.repository.TripMemberRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock private NotificationRepository notificationRepository;
    @Mock private TripMemberRepository tripMemberRepository;

    @InjectMocks private NotificationService notificationService;

    private User user;
    private Trip trip;

    @BeforeEach
    void setUp() {
        user = User.builder().id(1L).name("Alice").email("alice@test.com").build();
        trip = Trip.builder().id(10L).city("Tokyo").title("Tokyo trip").build();
    }

    @Test
    void getNotifications_shouldReturnNotifications() {
        Notification n = Notification.builder().id(1L).user(user).trip(trip).type("FRIEND_REQUEST").message("msg").build();
        when(notificationRepository.findByUserIdOrderByCreatedAtDesc(1L)).thenReturn(List.of(n));

        List<Notification> result = notificationService.getNotifications(1L);

        assertEquals(1, result.size());
        assertEquals(10L, result.get(0).getNotifTripId());
        assertEquals("Tokyo", result.get(0).getNotifTripName());
    }

    @Test
    void getNotifications_shouldHandleNullTrip() {
        Notification n = Notification.builder().id(1L).user(user).type("SYSTEM").message("msg").build();
        when(notificationRepository.findByUserIdOrderByCreatedAtDesc(1L)).thenReturn(List.of(n));

        List<Notification> result = notificationService.getNotifications(1L);

        assertEquals(1, result.size());
        assertNull(result.get(0).getNotifTripId());
    }

    @Test
    void getUnreadCount_shouldReturnCount() {
        when(notificationRepository.countByUserIdAndReadFalse(1L)).thenReturn(3);

        assertEquals(3, notificationService.getUnreadCount(1L));
    }

    @Test
    void markRead_shouldSetReadTrue() {
        Notification n = Notification.builder().id(1L).user(user).read(false).build();
        when(notificationRepository.findById(1L)).thenReturn(Optional.of(n));

        notificationService.markRead(1L, 1L);

        assertTrue(n.isRead());
        verify(notificationRepository).save(n);
    }

    @Test
    void markRead_shouldNotUpdate_whenDifferentUser() {
        Notification n = Notification.builder().id(1L).user(user).read(false).build();
        when(notificationRepository.findById(1L)).thenReturn(Optional.of(n));

        notificationService.markRead(1L, 999L);

        assertFalse(n.isRead());
        verify(notificationRepository, never()).save(any());
    }

    @Test
    void markRead_shouldHandleMissing() {
        when(notificationRepository.findById(999L)).thenReturn(Optional.empty());

        notificationService.markRead(999L, 1L);

        verify(notificationRepository, never()).save(any());
    }

    @Test
    void markAllRead_shouldCallRepository() {
        notificationService.markAllRead(1L);

        verify(notificationRepository).markAllRead(1L);
    }

    @Test
    void notifyUser_shouldSaveAndTrim() {
        when(notificationRepository.findByUserIdOrderByCreatedAtDesc(1L)).thenReturn(new ArrayList<>());

        notificationService.notifyUser(user, trip, "FRIEND_REQUEST", "You have a request");

        verify(notificationRepository).save(any(Notification.class));
    }

    @Test
    void trimNotifications_shouldDeleteExcess() {
        List<Notification> notifications = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            notifications.add(Notification.builder().id((long) i).user(user).build());
        }
        when(notificationRepository.findByUserIdOrderByCreatedAtDesc(1L)).thenReturn(notifications);

        notificationService.trimNotifications(1L, 10);

        verify(notificationRepository).deleteAll(notifications.subList(10, 12));
    }

    @Test
    void trimNotifications_shouldNotDelete_whenUnderLimit() {
        when(notificationRepository.findByUserIdOrderByCreatedAtDesc(1L)).thenReturn(List.of());

        notificationService.trimNotifications(1L, 10);

        verify(notificationRepository, never()).deleteAll(any());
    }

    @Test
    void clearAll_shouldCallRepository() {
        notificationService.clearAll(1L);

        verify(notificationRepository).deleteByUserId(1L);
    }

    @Test
    void notifyTripMembers_shouldNotifyAllExceptExcluded() {
        User bob = User.builder().id(2L).name("Bob").email("bob@test.com").build();
        TripMember m1 = TripMember.builder().trip(trip).user(user).build();
        TripMember m2 = TripMember.builder().trip(trip).user(bob).build();
        when(tripMemberRepository.findByTripId(10L)).thenReturn(List.of(m1, m2));
        when(notificationRepository.findByUserIdOrderByCreatedAtDesc(any())).thenReturn(new ArrayList<>());

        notificationService.notifyTripMembers(trip, 1L, "UPDATE", "Trip updated");

        verify(notificationRepository, times(1)).save(any(Notification.class));
    }
}
