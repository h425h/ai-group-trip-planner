package com.example.demo.integration;

import com.example.demo.model.*;
import com.example.demo.repository.*;
import com.example.demo.service.EmailService;
import com.example.demo.service.GeminiOverloadedException;
import com.example.demo.service.GeminiService;
import org.junit.jupiter.api.BeforeEach;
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
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class TripSystemTest {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private TripMemberRepository tripMemberRepository;
    @Autowired private TripRepository tripRepository;
    @Autowired private ExpenseRepository expenseRepository;
    @Autowired private InvitationRepository invitationRepository;

    @MockitoBean private GeminiService geminiService;
    @MockitoBean private EmailService emailService;
    @MockitoSpyBean private ExpenseShareRepository expenseShareRepoSpy;

    private final ObjectMapper om = new ObjectMapper();

    @BeforeEach
    void setUp() {
        when(geminiService.isAvailable()).thenReturn(false);
        when(geminiService.getProvider()).thenReturn("none");
        when(geminiService.isGeminiAvailable()).thenReturn(false);
        when(geminiService.isGroqAvailable()).thenReturn(false);
    }

    private MockHttpSession signupAndVerify(String name, String email) throws Exception {
        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"" + name + "\",\"email\":\"" + email + "\",\"password\":\"Pass1234!\"}"))
                .andExpect(status().isOk());

        User user = userRepository.findByEmail(email).orElseThrow();
        String token = user.getVerificationToken();

        MvcResult result = mockMvc.perform(post("/api/auth/verify")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"" + token + "\"}"))
                .andExpect(status().isOk())
                .andReturn();

        return (MockHttpSession) result.getRequest().getSession();
    }

    @Test
    void fullFlow_signupThroughCalendarExport() throws Exception {
        MockHttpSession session = signupAndVerify("Alice", "alice@flow.com");
        User alice = userRepository.findByEmail("alice@flow.com").orElseThrow();

        MvcResult tripResult = mockMvc.perform(post("/api/trips").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"destination\":\"Tokyo\",\"people\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.city").value("Tokyo"))
                .andReturn();

        JsonNode tripJson = om.readTree(tripResult.getResponse().getContentAsString());
        long tripId = tripJson.get("id").longValue();

        MvcResult proposeResult = mockMvc.perform(post("/api/trips/" + tripId + "/itinerary/propose").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dayNumber\":\"1\",\"name\":\"Temple Visit\",\"time\":\"09:00\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Temple Visit"))
                .andExpect(jsonPath("$.source").value("MANUAL"))
                .andExpect(jsonPath("$.status").value("PROPOSED"))
                .andReturn();

        JsonNode stopJson = om.readTree(proposeResult.getResponse().getContentAsString());
        long stopId = stopJson.get("id").longValue();

        mockMvc.perform(post("/api/trips/itinerary/" + stopId + "/vote").session(session))
                .andExpect(status().isOk());

        mockMvc.perform(put("/api/trips/itinerary/" + stopId + "/status").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CONFIRMED\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/trips/" + tripId + "/expenses").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paidById\":" + alice.getId() + ",\"amount\":\"100.00\",\"currency\":\"USD\",\"category\":\"Food\",\"splitAmong\":[" + alice.getId() + "]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.category").value("Food"));

        mockMvc.perform(get("/api/trips/" + tripId + "/expenses").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.expenses[0].amount").value(100.0));

        mockMvc.perform(get("/api/trips/" + tripId + "/calendar").session(session))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "text/calendar"));

        mockMvc.perform(post("/api/auth/logout").session(session))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/trips").session(session))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void multiUserFlow_inviteAcceptProposeVoteConfirmExpense() throws Exception {
        MockHttpSession ownerSession = signupAndVerify("Owner", "owner@flow.com");
        MockHttpSession editorSession = signupAndVerify("Editor", "editor@flow.com");
        User owner = userRepository.findByEmail("owner@flow.com").orElseThrow();
        User editor = userRepository.findByEmail("editor@flow.com").orElseThrow();

        MvcResult tripResult = mockMvc.perform(post("/api/trips").session(ownerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"destination\":\"Paris\",\"people\":3}"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode tripJson = om.readTree(tripResult.getResponse().getContentAsString());
        long tripId = tripJson.get("id").longValue();

        MvcResult inviteResult = mockMvc.perform(post("/api/trips/" + tripId + "/invite").session(ownerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"editor@flow.com\",\"role\":\"EDITOR\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andReturn();

        JsonNode inviteJson = om.readTree(inviteResult.getResponse().getContentAsString());
        long invId = inviteJson.get("id").longValue();

        mockMvc.perform(post("/api/trips/invitations/" + invId + "/accept").session(editorSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Invitation accepted"));

        assertThat(tripMemberRepository.findByTripIdAndUserId(tripId, editor.getId())).isPresent();

        MvcResult proposeResult = mockMvc.perform(post("/api/trips/" + tripId + "/itinerary/propose").session(editorSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dayNumber\":\"1\",\"name\":\"Eiffel Tower\",\"time\":\"10:00\"}"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode stopJson = om.readTree(proposeResult.getResponse().getContentAsString());
        long stopId = stopJson.get("id").longValue();

        mockMvc.perform(post("/api/trips/itinerary/" + stopId + "/vote").session(ownerSession))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/trips/itinerary/" + stopId + "/vote").session(editorSession))
                .andExpect(status().isOk());

        mockMvc.perform(put("/api/trips/itinerary/" + stopId + "/status").session(ownerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CONFIRMED\"}"))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/trips/" + tripId + "/expenses").session(ownerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paidById\":" + owner.getId() + ",\"amount\":\"200.00\",\"currency\":\"USD\",\"category\":\"Hotel\",\"splitAmong\":[" + owner.getId() + "," + editor.getId() + "]}"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/trips/" + tripId + "/expenses").session(editorSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.expenses[0].amount").value(200.0));
    }

    @Test
    void customSplit_andSettleShare() throws Exception {
        MockHttpSession ownerSession = signupAndVerify("Splitter", "splitter@flow.com");
        signupAndVerify("Splitee", "splitee@flow.com");
        User splitter = userRepository.findByEmail("splitter@flow.com").orElseThrow();
        User splitee = userRepository.findByEmail("splitee@flow.com").orElseThrow();

        MvcResult tripResult = mockMvc.perform(post("/api/trips").session(ownerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"destination\":\"Rome\",\"people\":2}"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode tripJson = om.readTree(tripResult.getResponse().getContentAsString());
        long tripId = tripJson.get("id").longValue();

        Trip tripEntity = tripRepository.findById(tripId).orElseThrow();
        tripMemberRepository.save(TripMember.builder()
                .trip(tripEntity).user(splitee).role("EDITOR").build());

        MvcResult expenseResult = mockMvc.perform(post("/api/trips/" + tripId + "/expenses").session(ownerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paidById\":" + splitter.getId() + ",\"amount\":\"150.00\",\"currency\":\"USD\",\"category\":\"Dining\",\"customShares\":[{\"userId\":" + splitter.getId() + ",\"amount\":\"100.00\"},{\"userId\":" + splitee.getId() + ",\"amount\":\"50.00\"}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.category").value("Dining"))
                .andReturn();

        JsonNode expenseJson = om.readTree(expenseResult.getResponse().getContentAsString());
        long expenseId = expenseJson.get("id").longValue();

        var sharesList = expenseShareRepoSpy.findByExpenseId(expenseId);
        assertThat(sharesList).hasSize(2);

        java.math.BigDecimal splitterShare = sharesList.stream()
                .filter(s -> s.getUser().getId().equals(splitter.getId()))
                .findFirst().orElseThrow().getAmount();
        java.math.BigDecimal spliteeShare = sharesList.stream()
                .filter(s -> s.getUser().getId().equals(splitee.getId()))
                .findFirst().orElseThrow().getAmount();

        assertThat(splitterShare).isEqualByComparingTo("100.00");
        assertThat(spliteeShare).isEqualByComparingTo("50.00");

        MvcResult balancesResult = mockMvc.perform(get("/api/trips/" + tripId + "/expenses").session(ownerSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.total").value(150.0))
                .andExpect(jsonPath("$.expenses[0].amount").value(150.0))
                .andReturn();

        JsonNode balancesJson = om.readTree(balancesResult.getResponse().getContentAsString());
        JsonNode balances = balancesJson.get("balances");
        for (JsonNode b : balances) {
            long uid = b.get("userId").longValue();
            if (uid == splitter.getId()) {
                assertThat(b.get("paid").decimalValue()).isEqualByComparingTo("150.00");
                assertThat(b.get("share").decimalValue()).isEqualByComparingTo("100.00");
                assertThat(b.get("net").decimalValue()).isEqualByComparingTo("50.00");
            } else if (uid == splitee.getId()) {
                assertThat(b.get("paid").decimalValue()).isEqualByComparingTo("0");
                assertThat(b.get("share").decimalValue()).isEqualByComparingTo("50.00");
                assertThat(b.get("net").decimalValue()).isEqualByComparingTo("-50.00");
            }
        }

        long settleShareId = sharesList.stream()
                .filter(s -> s.getUser().getId().equals(splitee.getId()))
                .findFirst().orElseThrow().getId();

        MockHttpSession spliteeSession = new MockHttpSession();
        spliteeSession.setAttribute("userId", splitee.getId());
        mockMvc.perform(post("/api/trips/expenses/shares/" + settleShareId + "/settle").session(spliteeSession))
                .andExpect(status().isOk());

        ExpenseShare settledShare = expenseShareRepoSpy.findById(settleShareId).orElseThrow();
        assertThat(settledShare.isSettled()).isTrue();

        ExpenseShare unsettledShare = sharesList.stream()
                .filter(s -> s.getUser().getId().equals(splitter.getId()))
                .findFirst().orElseThrow();
        ExpenseShare refreshedUnsettled = expenseShareRepoSpy.findById(unsettledShare.getId()).orElseThrow();
        assertThat(refreshedUnsettled.isSettled()).isFalse();
    }

    @Test
    void aiFlow_withMockedGeminiReturningJson() throws Exception {
        when(geminiService.isAvailable()).thenReturn(true);
        when(geminiService.getProvider()).thenReturn("gemini");
        when(geminiService.processInspiration(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn("[{\"name\":\"Senso-ji Temple\",\"note\":\"Historic temple\",\"category\":\"ACTIVITY\",\"time\":\"09:00\",\"duration\":60,\"confidence\":\"HIGH\",\"estimatedCostPerPerson\":0,\"suggestedDay\":1}]");

        MockHttpSession session = signupAndVerify("AiUser", "ai@flow.com");

        MvcResult tripResult = mockMvc.perform(post("/api/trips").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"destination\":\"Tokyo\",\"people\":1}"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode tripJson = om.readTree(tripResult.getResponse().getContentAsString());
        long tripId = tripJson.get("id").longValue();

        mockMvc.perform(post("/api/trips/" + tripId + "/inspirations/smart").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"TEXT\",\"content\":\"I want to visit temples\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.generatedStops[0].name").value("Senso-ji Temple"));

        mockMvc.perform(post("/api/trips/" + tripId + "/itinerary/generate").session(session))
                .andExpect(status().isOk());
    }

    @Test
    void aiFlow_geminiOverloaded_returnsErrorInBody() throws Exception {
        when(geminiService.isAvailable()).thenReturn(true);
        when(geminiService.getProvider()).thenReturn("gemini");
        when(geminiService.processInspiration(any(), any(), any(), any(), any(), any(), any()))
                .thenThrow(new GeminiOverloadedException("Service overloaded"));

        MockHttpSession session = signupAndVerify("OverloadUser", "overload@flow.com");

        MvcResult tripResult = mockMvc.perform(post("/api/trips").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"destination\":\"Berlin\",\"people\":1}"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode tripJson = om.readTree(tripResult.getResponse().getContentAsString());
        long tripId = tripJson.get("id").longValue();

        mockMvc.perform(post("/api/trips/" + tripId + "/inspirations/smart").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"TEXT\",\"content\":\"I want beer halls\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.aiError").value("Service overloaded"))
                .andExpect(jsonPath("$.generatedStops").isEmpty());
    }

    @Test
    void invalidInput_badExpenseAmount() throws Exception {
        MockHttpSession session = signupAndVerify("BadInput", "badinput@flow.com");
        User user = userRepository.findByEmail("badinput@flow.com").orElseThrow();

        MvcResult tripResult = mockMvc.perform(post("/api/trips").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"destination\":\"Madrid\",\"people\":1}"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode tripJson = om.readTree(tripResult.getResponse().getContentAsString());
        long tripId = tripJson.get("id").longValue();

        mockMvc.perform(post("/api/trips/" + tripId + "/expenses").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paidById\":" + user.getId() + ",\"amount\":\"-10\",\"currency\":\"USD\",\"category\":\"Food\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").exists());

        mockMvc.perform(post("/api/trips/" + tripId + "/expenses").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paidById\":" + user.getId() + ",\"amount\":\"100\",\"currency\":\"USD\",\"category\":\"\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void signupToLogout_fullFlow() throws Exception {
        mockMvc.perform(post("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"System Test\",\"email\":\"system@test.com\",\"password\":\"Pass1234!\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.needsVerification").value(true));

        mockMvc.perform(get("/api/auth/me"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/auth/logout"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Logged out"));
    }

    @Test
    void aiEndpoints_shouldGracefullyHandleUnavailableAi() throws Exception {
        mockMvc.perform(get("/api/trips/ai/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(false));
    }

    @Test
    void addExpense_shouldReturnErrorWhenShareSaveFails() throws Exception {
        MockHttpSession session = signupAndVerify("ErrorCheck", "errorcheck@flow.com");
        User user = userRepository.findByEmail("errorcheck@flow.com").orElseThrow();

        MvcResult tripResult = mockMvc.perform(post("/api/trips").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"destination\":\"London\",\"people\":1}"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode tripJson = om.readTree(tripResult.getResponse().getContentAsString());
        long tripId = tripJson.get("id").longValue();

        doThrow(new RuntimeException("Simulated DB failure"))
                .when(expenseShareRepoSpy).save(any(ExpenseShare.class));

        mockMvc.perform(post("/api/trips/" + tripId + "/expenses").session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paidById\":" + user.getId() + ",\"amount\":\"50.00\",\"currency\":\"USD\",\"category\":\"Food\",\"splitAmong\":[" + user.getId() + "]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").exists());

        reset(expenseShareRepoSpy);
    }
}
