package com.example.demo.service;

import com.example.demo.model.Friendship;
import com.example.demo.model.User;
import com.example.demo.repository.FriendshipRepository;
import com.example.demo.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class FriendshipServiceTest {

    @Mock
    private FriendshipRepository friendshipRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private NotificationService notificationService;

    @InjectMocks
    private FriendshipService friendshipService;

    private User sender;
    private User receiver;

    @BeforeEach
    void setUp() {
        sender = User.builder().id(1L).email("sender@example.com").name("Sender").build();
        receiver = User.builder().id(2L).email("receiver@example.com").name("Receiver").build();
    }

    @Test
    void sendRequest_shouldThrowException_whenSenderNotFound() {
        when(userRepository.findById(1L)).thenReturn(Optional.empty());

        IllegalStateException ex = assertThrows(IllegalStateException.class, () ->
                friendshipService.sendRequest(1L, "receiver@example.com")
        );

        assertTrue(ex.getMessage().contains("not found"));
        verify(friendshipRepository, never()).save(any());
    }

    @Test
    void sendRequest_shouldThrowException_whenSendingToSelf() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(sender));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () ->
                friendshipService.sendRequest(1L, "sender@example.com")
        );

        assertTrue(ex.getMessage().toLowerCase().contains("yourself"));
        verify(friendshipRepository, never()).save(any());
    }

    @Test
    void sendRequest_shouldCreatePendingRequest_whenValid() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(sender));
        when(userRepository.findByEmail("receiver@example.com")).thenReturn(Optional.of(receiver));
        when(friendshipRepository.findBetween(1L, 2L)).thenReturn(Optional.empty());

        Friendship pending = Friendship.builder()
                .id(10L)
                .sender(sender)
                .receiver(receiver)
                .status("PENDING")
                .build();
        when(friendshipRepository.save(any(Friendship.class))).thenReturn(pending);

        Friendship result = friendshipService.sendRequest(1L, "receiver@example.com");

        assertNotNull(result);
        assertEquals("PENDING", result.getStatus());
        verify(friendshipRepository).save(any(Friendship.class));
        verify(notificationService).notifyUser(eq(receiver), isNull(), eq("FRIEND_REQUEST"), anyString());
    }

    @Test
    void sendRequest_shouldThrow_whenReceiverNotFound() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(sender));
        when(userRepository.findByEmail("nobody@example.com")).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class, () ->
                friendshipService.sendRequest(1L, "nobody@example.com"));
    }

    @Test
    void sendRequest_shouldThrow_whenAlreadyFriends() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(sender));
        when(userRepository.findByEmail("receiver@example.com")).thenReturn(Optional.of(receiver));
        Friendship existing = Friendship.builder().id(10L).sender(sender).receiver(receiver).status("ACCEPTED").build();
        when(friendshipRepository.findBetween(1L, 2L)).thenReturn(Optional.of(existing));

        assertThrows(IllegalArgumentException.class, () ->
                friendshipService.sendRequest(1L, "receiver@example.com"));
    }

    @Test
    void sendRequest_shouldThrow_whenPendingAlreadySent() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(sender));
        when(userRepository.findByEmail("receiver@example.com")).thenReturn(Optional.of(receiver));
        Friendship existing = Friendship.builder().id(10L).sender(sender).receiver(receiver).status("PENDING").build();
        when(friendshipRepository.findBetween(1L, 2L)).thenReturn(Optional.of(existing));

        assertThrows(IllegalArgumentException.class, () ->
                friendshipService.sendRequest(1L, "receiver@example.com"));
    }

    @Test
    void sendRequest_shouldAutoAccept_whenPendingFromReceiver() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(sender));
        when(userRepository.findByEmail("receiver@example.com")).thenReturn(Optional.of(receiver));
        Friendship existing = Friendship.builder().id(10L).sender(receiver).receiver(sender).status("PENDING").build();
        when(friendshipRepository.findBetween(1L, 2L)).thenReturn(Optional.of(existing));

        Friendship result = friendshipService.sendRequest(1L, "receiver@example.com");

        assertEquals("ACCEPTED", result.getStatus());
        verify(friendshipRepository).save(existing);
    }

    @Test
    void sendRequest_shouldResend_whenPreviouslyDeclined() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(sender));
        when(userRepository.findByEmail("receiver@example.com")).thenReturn(Optional.of(receiver));
        Friendship existing = Friendship.builder().id(10L).sender(receiver).receiver(sender).status("DECLINED")
                .createdAt(java.time.LocalDateTime.now().minusDays(1)).build();
        when(friendshipRepository.findBetween(1L, 2L)).thenReturn(Optional.of(existing));

        Friendship result = friendshipService.sendRequest(1L, "receiver@example.com");

        assertEquals("PENDING", result.getStatus());
        assertEquals(sender, result.getSender());
    }

    @Test
    void acceptRequest_shouldAccept() {
        Friendship f = Friendship.builder().id(10L).sender(sender).receiver(receiver).status("PENDING").build();
        when(friendshipRepository.findById(10L)).thenReturn(Optional.of(f));

        Friendship result = friendshipService.acceptRequest(10L, 2L);

        assertEquals("ACCEPTED", result.getStatus());
    }

    @Test
    void acceptRequest_shouldThrow_whenNotReceiver() {
        Friendship f = Friendship.builder().id(10L).sender(sender).receiver(receiver).status("PENDING").build();
        when(friendshipRepository.findById(10L)).thenReturn(Optional.of(f));

        assertThrows(IllegalArgumentException.class, () ->
                friendshipService.acceptRequest(10L, 1L));
    }

    @Test
    void acceptRequest_shouldThrow_whenNotPending() {
        Friendship f = Friendship.builder().id(10L).sender(sender).receiver(receiver).status("ACCEPTED").build();
        when(friendshipRepository.findById(10L)).thenReturn(Optional.of(f));

        assertThrows(IllegalArgumentException.class, () ->
                friendshipService.acceptRequest(10L, 2L));
    }

    @Test
    void declineRequest_shouldDecline() {
        Friendship f = Friendship.builder().id(10L).sender(sender).receiver(receiver).status("PENDING").build();
        when(friendshipRepository.findById(10L)).thenReturn(Optional.of(f));

        Friendship result = friendshipService.declineRequest(10L, 2L);

        assertEquals("DECLINED", result.getStatus());
    }

    @Test
    void declineRequest_shouldThrow_whenNotReceiver() {
        Friendship f = Friendship.builder().id(10L).sender(sender).receiver(receiver).status("PENDING").build();
        when(friendshipRepository.findById(10L)).thenReturn(Optional.of(f));

        assertThrows(IllegalArgumentException.class, () ->
                friendshipService.declineRequest(10L, 1L));
    }

    @Test
    void removeFriend_shouldDelete() {
        Friendship f = Friendship.builder().id(10L).sender(sender).receiver(receiver).status("ACCEPTED").build();
        when(friendshipRepository.findById(10L)).thenReturn(Optional.of(f));

        friendshipService.removeFriend(10L, 1L);

        verify(friendshipRepository).delete(f);
    }

    @Test
    void removeFriend_shouldThrow_whenNotParty() {
        User other = User.builder().id(3L).name("Other").email("other@test.com").build();
        Friendship f = Friendship.builder().id(10L).sender(sender).receiver(receiver).status("ACCEPTED").build();
        when(friendshipRepository.findById(10L)).thenReturn(Optional.of(f));

        assertThrows(IllegalArgumentException.class, () ->
                friendshipService.removeFriend(10L, 3L));
    }

    @Test
    void cancelRequest_shouldDelete() {
        Friendship f = Friendship.builder().id(10L).sender(sender).receiver(receiver).status("PENDING").build();
        when(friendshipRepository.findById(10L)).thenReturn(Optional.of(f));

        friendshipService.cancelRequest(10L, 1L);

        verify(friendshipRepository).delete(f);
    }

    @Test
    void cancelRequest_shouldThrow_whenNotSender() {
        Friendship f = Friendship.builder().id(10L).sender(sender).receiver(receiver).status("PENDING").build();
        when(friendshipRepository.findById(10L)).thenReturn(Optional.of(f));

        assertThrows(IllegalArgumentException.class, () ->
                friendshipService.cancelRequest(10L, 2L));
    }

    @Test
    void cancelRequest_shouldThrow_whenNotPending() {
        Friendship f = Friendship.builder().id(10L).sender(sender).receiver(receiver).status("ACCEPTED").build();
        when(friendshipRepository.findById(10L)).thenReturn(Optional.of(f));

        assertThrows(IllegalArgumentException.class, () ->
                friendshipService.cancelRequest(10L, 1L));
    }

    @Test
    void getFriends_shouldReturnMappedData() {
        Friendship f = Friendship.builder().id(10L).sender(sender).receiver(receiver).status("ACCEPTED")
                .createdAt(java.time.LocalDateTime.of(2026, 1, 1, 0, 0)).build();
        when(friendshipRepository.findAcceptedFriendships(1L)).thenReturn(List.of(f));

        List<Map<String, Object>> result = friendshipService.getFriends(1L);

        assertEquals(1, result.size());
        assertEquals("Receiver", result.get(0).get("name"));
        assertEquals(2L, result.get(0).get("friendId"));
    }

    @Test
    void getPendingReceived_shouldReturnList() {
        Friendship f = Friendship.builder().id(10L).sender(sender).receiver(receiver).status("PENDING").build();
        when(friendshipRepository.findPendingReceived(2L)).thenReturn(List.of(f));

        List<Friendship> result = friendshipService.getPendingReceived(2L);

        assertEquals(1, result.size());
    }

    @Test
    void getPendingSent_shouldReturnList() {
        Friendship f = Friendship.builder().id(10L).sender(sender).receiver(receiver).status("PENDING").build();
        when(friendshipRepository.findPendingSent(1L)).thenReturn(List.of(f));

        List<Friendship> result = friendshipService.getPendingSent(1L);

        assertEquals(1, result.size());
    }

    @Test
    void searchUsers_shouldReturnResults() {
        when(userRepository.searchByNameOrEmail("rec")).thenReturn(List.of(receiver));
        when(friendshipRepository.findBetween(1L, 2L)).thenReturn(Optional.empty());

        List<Map<String, Object>> result = friendshipService.searchUsers("rec", 1L);

        assertEquals(1, result.size());
        assertEquals("Receiver", result.get(0).get("name"));
    }

    @Test
    void searchUsers_shouldReturnEmpty_whenQueryTooShort() {
        List<Map<String, Object>> result = friendshipService.searchUsers("a", 1L);

        assertTrue(result.isEmpty());
    }

    @Test
    void searchUsers_shouldExcludeCurrentUser() {
        when(userRepository.searchByNameOrEmail("sender")).thenReturn(List.of(sender));

        List<Map<String, Object>> result = friendshipService.searchUsers("sender", 1L);

        assertTrue(result.isEmpty());
    }
}
