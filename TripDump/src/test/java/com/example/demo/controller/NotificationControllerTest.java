package com.example.demo.controller;

import com.example.demo.model.Notification;
import com.example.demo.service.NotificationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Controller slice test — mocked services, tests HTTP layer only. */
@SpringBootTest
@AutoConfigureMockMvc
class NotificationControllerTest {

    @Autowired private MockMvc mockMvc;

    @MockitoBean private NotificationService notificationService;

    @Test
    void getNotifications_shouldReturn401_whenUnauthenticated() throws Exception {
        mockMvc.perform(get("/api/notifications"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void getNotifications_shouldReturn200_whenAuthenticated() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userId", 1L);
        when(notificationService.getNotifications(1L)).thenReturn(List.of());
        when(notificationService.getUnreadCount(1L)).thenReturn(0);

        mockMvc.perform(get("/api/notifications").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.unreadCount").value(0));
    }

    @Test
    void markRead_shouldReturn401_whenUnauthenticated() throws Exception {
        mockMvc.perform(post("/api/notifications/1/read"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void markRead_shouldReturn200_whenAuthenticated() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userId", 1L);

        mockMvc.perform(post("/api/notifications/1/read").session(session))
                .andExpect(status().isOk());

        verify(notificationService).markRead(1L, 1L);
    }

    @Test
    void markAllRead_shouldReturn200() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userId", 1L);

        mockMvc.perform(post("/api/notifications/read-all").session(session))
                .andExpect(status().isOk());

        verify(notificationService).markAllRead(1L);
    }

    @Test
    void clearAll_shouldReturn200() throws Exception {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userId", 1L);

        mockMvc.perform(delete("/api/notifications").session(session))
                .andExpect(status().isOk());

        verify(notificationService).clearAll(1L);
    }

    @Test
    void clearAll_shouldReturn401_whenUnauthenticated() throws Exception {
        mockMvc.perform(delete("/api/notifications"))
                .andExpect(status().isUnauthorized());
    }
}
