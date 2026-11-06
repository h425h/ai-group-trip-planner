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
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Reciprocal requests, stale invitations, privacy and search edge cases. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class FriendshipBranchBoundariesTest {
    @Mock FriendshipRepository friendships;
    @Mock UserRepository users;
    @Mock NotificationService notifications;
    @InjectMocks FriendshipService service;

    private User sender;
    private User receiver;
    private Friendship request;

    @BeforeEach void setup() {
        sender = User.builder().id(1L).name("Alice").email("alice@example.com").avatarColor("blue").build();
        receiver = User.builder().id(2L).name("Bob").email("bob@example.com").avatarColor("red").build();
        request = Friendship.builder().id(7L).sender(sender).receiver(receiver).status("PENDING")
                .createdAt(LocalDateTime.of(2026, 11, 1, 12, 0)).build();
        when(users.findById(1L)).thenReturn(Optional.of(sender));
        when(users.findByEmail("bob@example.com")).thenReturn(Optional.of(receiver));
        when(friendships.findById(7L)).thenReturn(Optional.of(request));
    }

    @Test void requestRejectedForSelfMissingUsersAndAlreadyFriends() {
        assertThrows(IllegalArgumentException.class, () -> service.sendRequest(1L, "ALICE@example.com"));
        assertThrows(IllegalStateException.class, () -> service.sendRequest(50L, "bob@example.com"));
        assertThrows(IllegalArgumentException.class, () -> service.sendRequest(1L, "missing@example.com"));
        request.setStatus("ACCEPTED");
        when(friendships.findBetween(1L, 2L)).thenReturn(Optional.of(request));
        assertThrows(IllegalArgumentException.class, () -> service.sendRequest(1L, "bob@example.com"));
    }

    @Test void originalPendingRequestCannotBeDuplicatedButReciprocalRequestAccepts() {
        when(friendships.findBetween(1L, 2L)).thenReturn(Optional.of(request));
        assertThrows(IllegalArgumentException.class, () -> service.sendRequest(1L, "bob@example.com"));
        Friendship reverse = Friendship.builder().id(8L).sender(receiver).receiver(sender).status("PENDING").build();
        when(friendships.findBetween(1L, 2L)).thenReturn(Optional.of(reverse));
        Friendship accepted = service.sendRequest(1L, "bob@example.com");
        assertEquals("ACCEPTED", accepted.getStatus());
        verify(friendships).save(reverse);
        verifyNoInteractions(notifications);
    }

    @Test void declinedRequestMayBeSentAgainAndNewRequestNotifiesReceiver() {
        request.setStatus("DECLINED");
        when(friendships.findBetween(1L, 2L)).thenReturn(Optional.of(request));
        Friendship renewed = service.sendRequest(1L, "bob@example.com");
        assertEquals("PENDING", renewed.getStatus());
        assertEquals(1L, renewed.getSender().getId());
        assertEquals(2L, renewed.getReceiver().getId());
        when(friendships.findBetween(1L, 2L)).thenReturn(Optional.empty());
        Friendship fresh = service.sendRequest(1L, "bob@example.com");
        assertEquals(1L, fresh.getSenderId());
        assertEquals(2L, fresh.getReceiverId());
        verify(notifications).notifyUser(eq(receiver), isNull(), eq("FRIEND_REQUEST"), contains("Alice"));
    }

    @Test void acceptAndDeclineValidateOwnershipAndPendingStatus() {
        assertThrows(IllegalArgumentException.class, () -> service.acceptRequest(999L, 2L));
        assertThrows(IllegalArgumentException.class, () -> service.acceptRequest(7L, 1L));
        assertThrows(IllegalArgumentException.class, () -> service.declineRequest(7L, 1L));
        request.setStatus("ACCEPTED");
        assertThrows(IllegalArgumentException.class, () -> service.acceptRequest(7L, 2L));
        assertThrows(IllegalArgumentException.class, () -> service.declineRequest(7L, 2L));
        request.setStatus("PENDING");
        assertEquals("ACCEPTED", service.acceptRequest(7L, 2L).getStatus());
        request.setStatus("PENDING");
        assertEquals("DECLINED", service.declineRequest(7L, 2L).getStatus());
    }

    @Test void removalAndCancellationRequireTheRightParty() {
        assertThrows(IllegalArgumentException.class, () -> service.removeFriend(999L, 1L));
        assertThrows(IllegalArgumentException.class, () -> service.removeFriend(7L, 3L));
        service.removeFriend(7L, 1L);
        service.removeFriend(7L, 2L);
        verify(friendships, times(2)).delete(request);
        assertThrows(IllegalArgumentException.class, () -> service.cancelRequest(7L, 2L));
        request.setStatus("ACCEPTED");
        assertThrows(IllegalArgumentException.class, () -> service.cancelRequest(7L, 1L));
        request.setStatus("PENDING");
        service.cancelRequest(7L, 1L);
        verify(friendships, times(3)).delete(request);
    }

    @Test void friendListsExposeCorrectPerspectiveAndPendingAvatars() {
        when(friendships.findAcceptedFriendships(1L)).thenReturn(List.of(request));
        when(friendships.findAcceptedFriendships(2L)).thenReturn(List.of(request));
        assertEquals(2L, service.getFriends(1L).getFirst().get("friendId"));
        assertEquals(1L, service.getFriends(2L).getFirst().get("friendId"));
        when(friendships.findPendingReceived(2L)).thenReturn(List.of(request));
        when(friendships.findPendingSent(1L)).thenReturn(List.of(request));
        assertEquals("Alice", service.getPendingReceived(2L).getFirst().getSenderName());
        assertEquals("Bob", service.getPendingSent(1L).getFirst().getReceiverName());
    }

    @Test void searchExcludesSelfAndDistinguishesNoRequestOutgoingIncoming() {
        assertTrue(service.searchUsers(null, 1L).isEmpty());
        assertTrue(service.searchUsers("a", 1L).isEmpty());
        when(users.searchByNameOrEmail("bob")).thenReturn(List.of(sender, receiver));
        var withoutRequest = service.searchUsers(" bob ", 1L);
        assertEquals(1, withoutRequest.size());
        assertEquals("null", withoutRequest.getFirst().get("friendStatus"));
        when(friendships.findBetween(1L, 2L)).thenReturn(Optional.of(request));
        var outgoing = service.searchUsers("bob", 1L);
        assertEquals("PENDING", outgoing.getFirst().get("friendStatus"));
        assertEquals("true", outgoing.getFirst().get("iAmSender"));
        request.setSender(receiver); request.setReceiver(sender);
        var incoming = service.searchUsers("bob", 1L);
        assertEquals("false", incoming.getFirst().get("iAmSender"));
    }
}
