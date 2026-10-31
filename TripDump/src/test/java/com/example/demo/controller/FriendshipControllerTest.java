package com.example.demo.controller;

import com.example.demo.service.FriendshipService;
import com.example.demo.repository.UserRepository;
import com.example.demo.model.User;
import com.example.demo.config.CsrfTokenService;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class FriendshipControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private FriendshipService friendshipService;

    @MockitoBean
    private UserRepository users;

    @Autowired
    private CsrfTokenService csrfTokens;

    @Test
    void getFriends_shouldReturn401_whenUnauthenticated() throws Exception {
        mockMvc.perform(get("/api/friends"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.error").value("Please sign in to continue."));
    }

    @Test
    void getFriends_shouldReturnData_whenAuthenticated() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userId", 1L);
        session.setAttribute("sessionVersion", 0L);
        when(users.findById(1L)).thenReturn(java.util.Optional.of(User.builder().id(1L).sessionVersion(0L).build()));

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
        session.setAttribute("sessionVersion", 0L);
        when(users.findById(1L)).thenReturn(java.util.Optional.of(User.builder().id(1L).sessionVersion(0L).build()));

        mockMvc.perform(post("/api/friends/request")
                        .session(session)
                        .header("X-CSRF-Token", csrfTokens.token(session))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Email is required"));
    }
}
