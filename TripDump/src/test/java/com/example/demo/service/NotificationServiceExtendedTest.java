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
class NotificationServiceExtendedTest {
    @Mock NotificationRepository notifications;
    @Mock TripMemberRepository members;
    @InjectMocks NotificationService service;

    @Test void notificationsIncludeTripMetadata() {
        Notification n = Notification.builder().user(User.builder().id(1L).build())
                .trip(Trip.builder().id(7L).city("Athens").build()).type("CHAT_MENTION").message("Hi").build();
        when(notifications.findByUserIdOrderByCreatedAtDesc(1L)).thenReturn(List.of(n));
        List<Notification> actual = service.getNotifications(1L);
        assertEquals(7L, actual.get(0).getNotifTripId());
        assertEquals("Athens", actual.get(0).getNotifTripName());
    }
    @Test void countsUnreadNotifications() {
        when(notifications.countByUserIdAndReadFalse(1L)).thenReturn(4);
        assertEquals(4, service.getUnreadCount(1L));
    }
    @Test void onlyRecipientMayMarkNotificationRead() {
        Notification n = Notification.builder().id(5L).user(User.builder().id(1L).build()).build();
        when(notifications.findById(5L)).thenReturn(Optional.of(n));
        service.markRead(5L, 2L);
        assertFalse(n.isRead());
        verify(notifications, never()).save(any());
        service.markRead(5L, 1L);
        assertTrue(n.isRead());
        verify(notifications).save(n);
    }
    @Test void supportsMarkAllAndClearAll() {
        service.markAllRead(1L); service.clearAll(1L);
        verify(notifications).markAllRead(1L);
        verify(notifications).deleteByUserId(1L);
    }
    @Test void trimsOlderNotificationsBeyondLimit() {
        List<Notification> rows = new ArrayList<>();
        for (int i = 0; i < 12; i++) rows.add(Notification.builder().id((long) i).build());
        when(notifications.findByUserIdOrderByCreatedAtDesc(1L)).thenReturn(rows);
        service.trimNotifications(1L, 10);
        verify(notifications).deleteAll(rows.subList(10, 12));
    }
    @Test void notifiesAllTripMembersExceptSender() {
        Trip trip = Trip.builder().id(7L).city("Athens").build();
        User sender = User.builder().id(1L).build();
        User recipient = User.builder().id(2L).build();
        when(members.findByTripId(7L)).thenReturn(List.of(
                TripMember.builder().user(sender).trip(trip).build(),
                TripMember.builder().user(recipient).trip(trip).build()));
        service.notifyTripMembers(trip, 1L, "UPDATE", "Trip changed");
        verify(notifications).save(argThat(n -> n.getUser() == recipient && n.getTrip() == trip));
        verify(notifications, never()).save(argThat(n -> n.getUser() == sender));
    }
}
