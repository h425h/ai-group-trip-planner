package com.example.demo.controller;

import com.example.demo.service.FriendshipService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.Map;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Controller slice test — mocked services, tests HTTP layer only. */
@SpringBootTest
@AutoConfigureMockMvc
class FriendshipControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private FriendshipService friendshipService;

    @Test
    void getFriends_shouldReturn401_whenUnauthenticated() throws Exception {
        mockMvc.perform(get("/api/friends"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Not authenticated"));
    }

    @Test
    void getFriends_shouldReturnData_whenAuthenticated() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userId", 1L);

        when(friendshipService.getFriends(1L)).thenReturn(List.of(Map.of("name", "Sam Lee")));
        when(friendshipService.getPendingReceived(1L)).thenReturn(List.of());
        when(friendshipService.getPendingSent(1L)).thenReturn(List.of());

        mockMvc.perform(get("/api/friends").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.friends[0].name").value("Sam Lee"));
    }

    @Test
    void sendRequest_shouldReturnBadRequest_whenEmailMissing() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userId", 1L);

        mockMvc.perform(post("/api/friends/request")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Email is required"));
    }

    @Test
    void sendRequest_shouldReturn200_whenValid() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userId", 1L);

        com.example.demo.model.Friendship friendship = com.example.demo.model.Friendship.builder()
                .id(1L).status("PENDING")
                .sender(com.example.demo.model.User.builder().id(1L).name("A").email("a@test.com").build())
                .receiver(com.example.demo.model.User.builder().id(2L).name("B").email("b@test.com").build())
                .build();
        when(friendshipService.sendRequest(1L, "b@test.com")).thenReturn(friendship);

        mockMvc.perform(post("/api/friends/request")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"b@test.com\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void acceptRequest_shouldReturn200() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userId", 1L);

        mockMvc.perform(post("/api/friends/1/accept").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Friend request accepted"));
    }

    @Test
    void declineRequest_shouldReturn200() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userId", 1L);

        mockMvc.perform(post("/api/friends/1/decline").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Friend request declined"));
    }

    @Test
    void removeFriend_shouldReturn200() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userId", 1L);

        mockMvc.perform(delete("/api/friends/1").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Friend removed"));
    }

    @Test
    void cancelRequest_shouldReturn200() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userId", 1L);

        mockMvc.perform(post("/api/friends/1/cancel").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Request cancelled"));
    }

    @Test
    void search_shouldReturn200() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userId", 1L);

        when(friendshipService.searchUsers("bob", 1L)).thenReturn(List.of());

        mockMvc.perform(get("/api/friends/search?q=bob").session(session))
                .andExpect(status().isOk());
    }

    @Test
    void search_shouldReturn401_whenUnauthenticated() throws Exception {
        mockMvc.perform(get("/api/friends/search?q=bob"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void acceptRequest_shouldReturn401_whenUnauthenticated() throws Exception {
        mockMvc.perform(post("/api/friends/1/accept"))
                .andExpect(status().isUnauthorized());
    }
}