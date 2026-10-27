package com.example.demo.integration;

import com.example.demo.model.*;
import com.example.demo.repository.*;
import com.example.demo.service.EmailService;
import com.example.demo.service.GeminiService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Non-transactional test proving that ExpenseService.addExpense (line 24: @Transactional)
 * rolls back the Expense row when a subsequent ExpenseShare save fails.
 * No class-level @Transactional so each service call runs in its own real transaction.
 */
@SpringBootTest
@AutoConfigureMockMvc
class ExpenseRollbackIT {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private ExpenseRepository expenseRepository;
    @Autowired private TripRepository tripRepository;
    @Autowired private TripMemberRepository tripMemberRepository;

    @MockitoBean private GeminiService geminiService;
    @MockitoBean private EmailService emailService;
    @MockitoSpyBean private ExpenseShareRepository expenseShareRepoSpy;

    private final ObjectMapper om = new ObjectMapper();

    @Test
    void shareSaveFailure_shouldRollbackExpenseRow() throws Exception {
        when(geminiService.isAvailable()).thenReturn(false);
        when(geminiService.getProvider()).thenReturn("none");
        when(geminiService.isGeminiAvailable()).thenReturn(false);
        when(geminiService.isGroqAvailable()).thenReturn(false);

        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Rollback\",\"email\":\"rollback@test.com\",\"password\":\"Pass1234!\"}"))
                .andExpect(status().isOk());

        User user = userRepository.findByEmail("rollback@test.com").orElseThrow();
        String token = user.getVerificationToken();

        MvcResult loginResult = mockMvc.perform(post("/api/auth/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + token + "\"}"))
                .andExpect(status().isOk())
                .andReturn();

        MockHttpSession session = (MockHttpSession) loginResult.getRequest().getSession();

        MvcResult tripResult = mockMvc.perform(post("/api/trips").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"destination\":\"London\",\"people\":1}"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode tripJson = om.readTree(tripResult.getResponse().getContentAsString());
        long tripId = tripJson.get("id").longValue();

        long expenseCountBefore = expenseRepository.count();

        doThrow(new RuntimeException("Simulated DB failure"))
                .when(expenseShareRepoSpy).save(any(ExpenseShare.class));

        mockMvc.perform(post("/api/trips/" + tripId + "/expenses").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paidById\":" + user.getId() + ",\"amount\":\"50.00\",\"currency\":\"USD\",\"category\":\"Food\",\"splitAmong\":[" + user.getId() + "]}"))
                .andExpect(status().isBadRequest());

        reset(expenseShareRepoSpy);

        long expenseCountAfter = expenseRepository.count();
        assertThat(expenseCountAfter).isEqualTo(expenseCountBefore);
    }
}
