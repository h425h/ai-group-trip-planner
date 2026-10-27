package com.example.demo.integration;

import com.example.demo.model.*;
import com.example.demo.repository.*;
import com.example.demo.service.EmailService;
import com.example.demo.service.GeminiService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class PermissionIT {

    @Autowired private MockMvc mockMvc;
    @Autowired private UserRepository userRepository;
    @Autowired private TripRepository tripRepository;
    @Autowired private TripMemberRepository tripMemberRepository;
    @Autowired private ItineraryStopRepository itineraryStopRepository;
    @Autowired private ExpenseRepository expenseRepository;
    @Autowired private ExpenseShareRepository expenseShareRepository;

    @MockitoBean private GeminiService geminiService;
    @MockitoBean private EmailService emailService;

    private User owner;
    private User editor;
    private User viewer;
    private Trip trip;
    private MockHttpSession ownerSession;
    private MockHttpSession editorSession;
    private MockHttpSession viewerSession;

    @BeforeEach
    void setUp() {
        when(geminiService.isAvailable()).thenReturn(false);
        when(geminiService.getProvider()).thenReturn("none");

        owner = userRepository.save(User.builder().name("Owner").email("owner@test.com").password("hash").build());
        editor = userRepository.save(User.builder().name("Editor").email("editor@test.com").password("hash").build());
        viewer = userRepository.save(User.builder().name("Viewer").email("viewer@test.com").password("hash").build());

        trip = tripRepository.save(Trip.builder().city("Tokyo").title("Tokyo trip").currency("USD").build());

        tripMemberRepository.save(TripMember.builder().trip(trip).user(owner).role("OWNER").build());
        tripMemberRepository.save(TripMember.builder().trip(trip).user(editor).role("EDITOR").build());
        tripMemberRepository.save(TripMember.builder().trip(trip).user(viewer).role("VIEWER").build());

        ownerSession = new MockHttpSession();
        ownerSession.setAttribute("userId", owner.getId());
        editorSession = new MockHttpSession();
        editorSession.setAttribute("userId", editor.getId());
        viewerSession = new MockHttpSession();
        viewerSession.setAttribute("userId", viewer.getId());
    }

    @Test
    void viewer_cannotProposeActivity() throws Exception {
        mockMvc.perform(post("/api/trips/" + trip.getId() + "/itinerary/propose").session(viewerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dayNumber\":\"1\",\"name\":\"Beach\",\"time\":\"09:00\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void editor_canProposeActivity() throws Exception {
        mockMvc.perform(post("/api/trips/" + trip.getId() + "/itinerary/propose").session(editorSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dayNumber\":\"1\",\"name\":\"Beach\",\"time\":\"09:00\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Beach"));
    }

    @Test
    void editor_cannotSetItemStatus() throws Exception {
        ItineraryStop stop = itineraryStopRepository.save(ItineraryStop.builder()
                .trip(trip).dayNumber(1).orderIndex(0).name("Activity").status("PROPOSED")
                .createdBy(editor).build());

        mockMvc.perform(put("/api/trips/itinerary/" + stop.getId() + "/status").session(editorSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CONFIRMED\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void owner_canSetItemStatus() throws Exception {
        ItineraryStop stop = itineraryStopRepository.save(ItineraryStop.builder()
                .trip(trip).dayNumber(1).orderIndex(0).name("Activity").status("PROPOSED")
                .createdBy(editor).build());

        mockMvc.perform(put("/api/trips/itinerary/" + stop.getId() + "/status").session(ownerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CONFIRMED\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void viewer_cannotAddInspiration() throws Exception {
        mockMvc.perform(post("/api/trips/" + trip.getId() + "/inspirations").session(viewerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"TEXT\",\"content\":\"Beach\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void viewer_cannotDeleteTrip() throws Exception {
        mockMvc.perform(delete("/api/trips/" + trip.getId()).session(viewerSession))
                .andExpect(status().isForbidden());
    }

    @Test
    void owner_canDeleteTrip() throws Exception {
        mockMvc.perform(delete("/api/trips/" + trip.getId()).session(ownerSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Trip deleted"));
    }

    // --- Vote permissions ---

    @Test
    void viewer_cannotVote() throws Exception {
        ItineraryStop stop = itineraryStopRepository.save(ItineraryStop.builder()
                .trip(trip).dayNumber(1).orderIndex(0).name("Activity").status("PROPOSED")
                .createdBy(owner).build());

        mockMvc.perform(post("/api/trips/itinerary/" + stop.getId() + "/vote").session(viewerSession))
                .andExpect(status().isForbidden());
    }

    @Test
    void editor_canVote() throws Exception {
        ItineraryStop stop = itineraryStopRepository.save(ItineraryStop.builder()
                .trip(trip).dayNumber(1).orderIndex(0).name("Activity").status("PROPOSED")
                .createdBy(owner).build());

        mockMvc.perform(post("/api/trips/itinerary/" + stop.getId() + "/vote").session(editorSession))
                .andExpect(status().isOk());
    }

    // --- Expense permissions ---

    @Test
    void viewer_cannotAddExpense() throws Exception {
        mockMvc.perform(post("/api/trips/" + trip.getId() + "/expenses").session(viewerSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paidById\":" + owner.getId() + ",\"amount\":\"50\",\"currency\":\"USD\",\"category\":\"Food\",\"splitAmong\":[" + owner.getId() + "]}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void editor_canAddExpense() throws Exception {
        mockMvc.perform(post("/api/trips/" + trip.getId() + "/expenses").session(editorSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paidById\":" + editor.getId() + ",\"amount\":\"50\",\"currency\":\"USD\",\"category\":\"Food\",\"splitAmong\":[" + editor.getId() + "]}"))
                .andExpect(status().isOk());
    }

    @Test
    void viewer_canReadExpenses() throws Exception {
        mockMvc.perform(get("/api/trips/" + trip.getId() + "/expenses").session(viewerSession))
                .andExpect(status().isOk());
    }

    // --- Non-member permissions ---

    @Test
    void nonMember_cannotAccessTrip() throws Exception {
        User outsider = userRepository.save(User.builder().name("Outsider").email("outsider@test.com").password("hash").build());
        MockHttpSession outsiderSession = new MockHttpSession();
        outsiderSession.setAttribute("userId", outsider.getId());

        mockMvc.perform(get("/api/trips/" + trip.getId()).session(outsiderSession))
                .andExpect(status().isForbidden());
    }

    @Test
    void nonMember_cannotProposeActivity() throws Exception {
        User outsider = userRepository.save(User.builder().name("Outsider").email("outsider2@test.com").password("hash").build());
        MockHttpSession outsiderSession = new MockHttpSession();
        outsiderSession.setAttribute("userId", outsider.getId());

        mockMvc.perform(post("/api/trips/" + trip.getId() + "/itinerary/propose").session(outsiderSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dayNumber\":\"1\",\"name\":\"Beach\",\"time\":\"09:00\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void nonMember_cannotVote() throws Exception {
        User outsider = userRepository.save(User.builder().name("Outsider").email("outsider3@test.com").password("hash").build());
        MockHttpSession outsiderSession = new MockHttpSession();
        outsiderSession.setAttribute("userId", outsider.getId());

        ItineraryStop stop = itineraryStopRepository.save(ItineraryStop.builder()
                .trip(trip).dayNumber(1).orderIndex(0).name("Activity").status("PROPOSED")
                .createdBy(owner).build());

        mockMvc.perform(post("/api/trips/itinerary/" + stop.getId() + "/vote").session(outsiderSession))
                .andExpect(status().isForbidden());
    }

    @Test
    void nonMember_cannotAddExpense() throws Exception {
        User outsider = userRepository.save(User.builder().name("Outsider").email("outsider4@test.com").password("hash").build());
        MockHttpSession outsiderSession = new MockHttpSession();
        outsiderSession.setAttribute("userId", outsider.getId());

        mockMvc.perform(post("/api/trips/" + trip.getId() + "/expenses").session(outsiderSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paidById\":" + owner.getId() + ",\"amount\":\"50\",\"currency\":\"USD\",\"category\":\"Food\",\"splitAmong\":[" + owner.getId() + "]}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void nonMember_cannotReadExpenses() throws Exception {
        User outsider = userRepository.save(User.builder().name("Outsider").email("outsider5@test.com").password("hash").build());
        MockHttpSession outsiderSession = new MockHttpSession();
        outsiderSession.setAttribute("userId", outsider.getId());

        mockMvc.perform(get("/api/trips/" + trip.getId() + "/expenses").session(outsiderSession))
                .andExpect(status().isForbidden());
    }

    // --- Membership check tests (previously @Disabled, now fixed) ---

    @Test
    void nonMember_shouldNotEditTrip() throws Exception {
        User outsider = userRepository.save(User.builder().name("Outsider").email("outsider6@test.com").password("hash").build());
        MockHttpSession outsiderSession = new MockHttpSession();
        outsiderSession.setAttribute("userId", outsider.getId());

        mockMvc.perform(put("/api/trips/" + trip.getId()).session(outsiderSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Hacked\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void nonMember_shouldNotReadInspirationHistory() throws Exception {
        User outsider = userRepository.save(User.builder().name("Outsider").email("outsider7@test.com").password("hash").build());
        MockHttpSession outsiderSession = new MockHttpSession();
        outsiderSession.setAttribute("userId", outsider.getId());

        mockMvc.perform(get("/api/trips/" + trip.getId() + "/inspirations/history").session(outsiderSession))
                .andExpect(status().isForbidden());
    }

    @Test
    void nonMember_shouldNotGenerateItinerary() throws Exception {
        User outsider = userRepository.save(User.builder().name("Outsider").email("outsider8@test.com").password("hash").build());
        MockHttpSession outsiderSession = new MockHttpSession();
        outsiderSession.setAttribute("userId", outsider.getId());

        mockMvc.perform(post("/api/trips/" + trip.getId() + "/itinerary/generate").session(outsiderSession))
                .andExpect(status().isForbidden());
    }

    @Test
    void nonMember_shouldNotUpdateStop() throws Exception {
        User outsider = userRepository.save(User.builder().name("Outsider").email("outsider9@test.com").password("hash").build());
        MockHttpSession outsiderSession = new MockHttpSession();
        outsiderSession.setAttribute("userId", outsider.getId());

        ItineraryStop stop = itineraryStopRepository.save(ItineraryStop.builder()
                .trip(trip).dayNumber(1).orderIndex(0).name("Activity").status("PROPOSED")
                .createdBy(owner).build());

        mockMvc.perform(put("/api/trips/itinerary/" + stop.getId()).session(outsiderSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Hacked\",\"dayNumber\":1}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void nonMember_shouldNotDeleteStop() throws Exception {
        User outsider = userRepository.save(User.builder().name("Outsider").email("outsider10@test.com").password("hash").build());
        MockHttpSession outsiderSession = new MockHttpSession();
        outsiderSession.setAttribute("userId", outsider.getId());

        ItineraryStop stop = itineraryStopRepository.save(ItineraryStop.builder()
                .trip(trip).dayNumber(1).orderIndex(0).name("Activity").status("PROPOSED")
                .createdBy(owner).build());

        mockMvc.perform(delete("/api/trips/itinerary/" + stop.getId()).session(outsiderSession))
                .andExpect(status().isForbidden());
    }

    @Test
    void nonMember_shouldNotToggleOwed() throws Exception {
        User outsider = userRepository.save(User.builder().name("Outsider").email("outsider11@test.com").password("hash").build());
        MockHttpSession outsiderSession = new MockHttpSession();
        outsiderSession.setAttribute("userId", outsider.getId());

        mockMvc.perform(post("/api/trips/" + trip.getId() + "/toggle-owed").session(outsiderSession))
                .andExpect(status().isForbidden());
    }

    @Test
    void unauthenticated_shouldNotExportCalendar() throws Exception {
        mockMvc.perform(get("/api/trips/" + trip.getId() + "/calendar"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void unauthenticated_shouldNotScrapeLink() throws Exception {
        mockMvc.perform(post("/api/trips/scrape-link")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://example.com\"}"))
                .andExpect(status().isUnauthorized());
    }

    // --- Delete expense permission ---

    @Test
    void nonMember_shouldNotDeleteExpense() throws Exception {
        User outsider = userRepository.save(User.builder().name("Outsider").email("outsider-exp@test.com").password("hash").build());
        MockHttpSession outsiderSession = new MockHttpSession();
        outsiderSession.setAttribute("userId", outsider.getId());

        Expense expense = expenseRepository.save(Expense.builder().trip(trip).paidBy(owner)
                .amount(new java.math.BigDecimal("50")).currency("USD").category("Food").build());

        mockMvc.perform(delete("/api/trips/expenses/" + expense.getId()).session(outsiderSession))
                .andExpect(status().isForbidden());
    }

    @Test
    void member_canDeleteExpense() throws Exception {
        Expense expense = expenseRepository.save(Expense.builder().trip(trip).paidBy(owner)
                .amount(new java.math.BigDecimal("50")).currency("USD").category("Food").build());

        mockMvc.perform(delete("/api/trips/expenses/" + expense.getId()).session(editorSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Expense deleted"));
    }

    // --- Settle share permission ---

    @Test
    void nonMember_shouldNotSettleShare() throws Exception {
        User outsider = userRepository.save(User.builder().name("Outsider").email("outsider-settle@test.com").password("hash").build());
        MockHttpSession outsiderSession = new MockHttpSession();
        outsiderSession.setAttribute("userId", outsider.getId());

        Expense expense = expenseRepository.save(Expense.builder().trip(trip).paidBy(owner)
                .amount(new java.math.BigDecimal("50")).currency("USD").category("Food").build());
        ExpenseShare share = expenseShareRepository.save(ExpenseShare.builder()
                .expense(expense).user(owner).amount(new java.math.BigDecimal("50")).settled(false).build());

        mockMvc.perform(post("/api/trips/expenses/shares/" + share.getId() + "/settle").session(outsiderSession))
                .andExpect(status().isForbidden());
    }

    @Test
    void member_canSettleShare() throws Exception {
        Expense expense = expenseRepository.save(Expense.builder().trip(trip).paidBy(owner)
                .amount(new java.math.BigDecimal("50")).currency("USD").category("Food").build());
        ExpenseShare share = expenseShareRepository.save(ExpenseShare.builder()
                .expense(expense).user(owner).amount(new java.math.BigDecimal("50")).settled(false).build());

        mockMvc.perform(post("/api/trips/expenses/shares/" + share.getId() + "/settle").session(editorSession))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Settled"));
    }

    // --- Clear inspiration history permission ---

    @Test
    void nonMember_shouldNotClearHistory() throws Exception {
        User outsider = userRepository.save(User.builder().name("Outsider").email("outsider-hist@test.com").password("hash").build());
        MockHttpSession outsiderSession = new MockHttpSession();
        outsiderSession.setAttribute("userId", outsider.getId());

        mockMvc.perform(post("/api/trips/inspirations/clear-history").session(outsiderSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tripId\":\"" + trip.getId() + "\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void member_canClearHistory() throws Exception {
        mockMvc.perform(post("/api/trips/inspirations/clear-history").session(editorSession)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tripId\":\"" + trip.getId() + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("History cleared"));
    }
}
