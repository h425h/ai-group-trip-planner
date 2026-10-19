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

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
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

        assertEquals("User not found", ex.getMessage());
        verify(friendshipRepository, never()).save(any());
    }

    @Test
    void sendRequest_shouldThrowException_whenSendingToSelf() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(sender));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () ->
                friendshipService.sendRequest(1L, "sender@example.com")
        );

        assertEquals("You can't add yourself as a friend", ex.getMessage());
        verify(friendshipRepository, never()).save(any());
    }

    @Test
    void sendRequest_shouldCreatePendingRequest_whenValid() {
        when(userRepository.findById(1L)).thenReturn(Optional.of(sender));
        when(userRepository.findByEmail("receiver@example.com")).thenReturn(Optional.of(receiver));
        when(friendshipRepository.findBetween(1L, 2L)).thenReturn(Optional.empty());

        Friendship pending = Friendship.builder()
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
}