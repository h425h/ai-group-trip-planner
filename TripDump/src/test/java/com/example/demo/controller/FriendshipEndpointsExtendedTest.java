package com.example.demo.controller;

import com.example.demo.model.Friendship;
import com.example.demo.service.FriendshipService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpSession;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class FriendshipEndpointsExtendedTest {
    @Test void anonymousCannotAccessFriendEndpoints() {
        FriendshipService service = mock(FriendshipService.class);
        FriendshipController controller = new FriendshipController(service);
        MockHttpSession session = new MockHttpSession();
        assertEquals(401, controller.getFriends(session).getStatusCode().value());
        assertEquals(401, controller.sendRequest(Map.of("email", "a@example.com"), session).getStatusCode().value());
        assertEquals(401, controller.acceptRequest(5L, session).getStatusCode().value());
        assertEquals(401, controller.declineRequest(5L, session).getStatusCode().value());
        assertEquals(401, controller.removeFriend(5L, session).getStatusCode().value());
        assertEquals(401, controller.cancelRequest(5L, session).getStatusCode().value());
        assertEquals(401, controller.searchUsers("A", session).getStatusCode().value());
        verifyNoInteractions(service);
    }
    @Test void authenticatedMemberCanManageFriends() {
        FriendshipService service = mock(FriendshipService.class);
        FriendshipController controller = new FriendshipController(service);
        MockHttpSession session = new MockHttpSession(); session.setAttribute("userId", 42L);
        when(service.sendRequest(42L, "a@example.com"))
                .thenReturn(Friendship.builder().status("PENDING").build());
        assertEquals(200, controller.getFriends(session).getStatusCode().value());
        assertEquals(400, controller.sendRequest(Map.of("email", " "), session).getStatusCode().value());
        assertEquals(200, controller.sendRequest(Map.of("email", " a@example.com "), session).getStatusCode().value());
        assertEquals(200, controller.acceptRequest(5L, session).getStatusCode().value());
        assertEquals(200, controller.declineRequest(5L, session).getStatusCode().value());
        assertEquals(200, controller.removeFriend(5L, session).getStatusCode().value());
        assertEquals(200, controller.cancelRequest(5L, session).getStatusCode().value());
        assertEquals(200, controller.searchUsers("a", session).getStatusCode().value());
        verify(service).sendRequest(42L, "a@example.com");
        verify(service).acceptRequest(5L, 42L);
        verify(service).declineRequest(5L, 42L);
        verify(service).removeFriend(5L, 42L);
        verify(service).cancelRequest(5L, 42L);
        verify(service).searchUsers("a", 42L);
    }
    @Test void invalidInvitationsAreClientErrors() {
        FriendshipService service = mock(FriendshipService.class);
        FriendshipController controller = new FriendshipController(service);
        MockHttpSession session = new MockHttpSession(); session.setAttribute("userId", 42L);
        when(service.sendRequest(42L, "self@example.com")).thenThrow(new IllegalArgumentException("Cannot friend yourself"));
        assertEquals(400, controller.sendRequest(Map.of("email", "self@example.com"), session).getStatusCode().value());
    }
}
