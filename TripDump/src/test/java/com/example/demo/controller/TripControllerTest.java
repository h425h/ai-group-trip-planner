package com.example.demo.controller;

import com.example.demo.dto.TripDetailResponse;
import com.example.demo.model.*;
import com.example.demo.repository.*;
import com.example.demo.service.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import org.mockito.MockedStatic;

import java.math.BigDecimal;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** Controller slice test — mocked services, tests HTTP layer only. */
@SpringBootTest
@AutoConfigureMockMvc
class TripControllerTest {

    @Autowired private MockMvc mockMvc;

    @MockitoBean private TripService tripService;
    @MockitoBean private VoteService voteService;
    @MockitoBean private ExpenseService expenseService;
    @MockitoBean private MembershipService membershipService;
    @MockitoBean private CalendarService calendarService;
    @MockitoBean private GeminiService geminiService;
    @MockitoBean private NotificationService notificationService;
    @MockitoBean private ChatMessageRepository chatMessageRepository;
    @MockitoBean private UserRepository userRepository;
    @MockitoBean private InvitationRepository invitationRepository;
    @MockitoBean private TripMemberRepository tripMemberRepository;
    @MockitoBean private ItineraryStopRepository itineraryStopRepository;

    private MockHttpSession authenticatedSession() {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userId", 1L);
        return session;
    }

    // --- Trip CRUD ---

    @Test
    void listTrips_shouldReturn401_whenUnauthenticated() throws Exception {
        mockMvc.perform(get("/api/trips"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void listTrips_shouldReturn200_whenAuthenticated() throws Exception {
        Trip trip = Trip.builder().id(1L).city("Tokyo").title("Tokyo trip").build();
        when(tripService.getTripsForUser(1L)).thenReturn(List.of(trip));

        mockMvc.perform(get("/api/trips").session(authenticatedSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].city").value("Tokyo"));
    }

    @Test
    void createTrip_shouldReturn200() throws Exception {
        Trip trip = Trip.builder().id(1L).city("Paris").title("Paris trip").build();
        when(tripService.createTrip(any(), eq(1L))).thenReturn(trip);

        mockMvc.perform(post("/api/trips").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"destination\":\"Paris\",\"people\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.city").value("Paris"));
    }

    @Test
    void getTripDetail_shouldReturn401_whenUnauthenticated() throws Exception {
        mockMvc.perform(get("/api/trips/1"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void getTripDetail_shouldReturn200_whenMember() throws Exception {
        Trip trip = Trip.builder().id(1L).city("Sydney").title("Sydney trip").build();
        TripDetailResponse detail = TripDetailResponse.builder()
                .trip(trip).itinerary(List.of()).members(List.of())
                .inspirations(List.of()).budgetItems(List.of())
                .invitations(List.of()).legs(List.of())
                .build();
        when(tripService.getTripDetail(1L, 1L)).thenReturn(detail);

        mockMvc.perform(get("/api/trips/1").session(authenticatedSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.trip.city").value("Sydney"));
    }

    @Test
    void deleteTrip_shouldReturn401_whenUnauthenticated() throws Exception {
        mockMvc.perform(delete("/api/trips/1"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void deleteTrip_shouldReturn200_whenOwner() throws Exception {
        mockMvc.perform(delete("/api/trips/1").session(authenticatedSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Trip deleted"));
    }

    @Test
    void editTrip_shouldReturn200() throws Exception {
        Trip trip = Trip.builder().id(1L).city("Updated").title("Updated title").build();
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L))
                .thenReturn(Optional.of(TripMember.builder().id(1L).role("EDITOR").build()));
        when(tripService.editTrip(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())).thenReturn(trip);

        mockMvc.perform(put("/api/trips/1").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"city\":\"Updated\",\"title\":\"Updated title\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.city").value("Updated"));
    }

    @Test
    void editTrip_shouldReturn403_whenNotMember() throws Exception {
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L)).thenReturn(Optional.empty());

        mockMvc.perform(put("/api/trips/1").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"city\":\"Hacked\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void editTrip_shouldReturn401_whenUnauthenticated() throws Exception {
        mockMvc.perform(put("/api/trips/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"city\":\"x\"}"))
                .andExpect(status().isUnauthorized());
    }

    // --- Voting ---

    @Test
    void toggleVote_shouldReturn401_whenUnauthenticated() throws Exception {
        mockMvc.perform(post("/api/trips/itinerary/1/vote"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void toggleVote_shouldReturn200_whenAuthenticated() throws Exception {
        when(voteService.toggleVote(1L, 1L)).thenReturn(true);
        when(voteService.getVoteCount(1L)).thenReturn(3);

        mockMvc.perform(post("/api/trips/itinerary/1/vote").session(authenticatedSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.voted").value(true))
                .andExpect(jsonPath("$.count").value(3));
    }

    @Test
    void toggleVote_shouldReturn403_whenNotMember() throws Exception {
        when(voteService.toggleVote(1L, 1L)).thenThrow(new IllegalStateException("Not a member of this trip"));

        mockMvc.perform(post("/api/trips/itinerary/1/vote").session(authenticatedSession()))
                .andExpect(status().isForbidden());
    }

    @Test
    void toggleVote_shouldReturn403_whenViewer() throws Exception {
        when(voteService.toggleVote(1L, 1L)).thenThrow(new IllegalStateException("Viewers cannot vote"));

        mockMvc.perform(post("/api/trips/itinerary/1/vote").session(authenticatedSession()))
                .andExpect(status().isForbidden());
    }

    // --- Item Status ---

    @Test
    void setItemStatus_shouldReturn401_whenUnauthenticated() throws Exception {
        mockMvc.perform(put("/api/trips/itinerary/1/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CONFIRMED\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void setItemStatus_shouldReturn200_whenValid() throws Exception {
        ItineraryStop stop = ItineraryStop.builder().id(1L).status("CONFIRMED").build();
        when(tripService.setItemStatus(1L, "CONFIRMED", 1L)).thenReturn(stop);

        mockMvc.perform(put("/api/trips/itinerary/1/status").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CONFIRMED\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void setItemStatus_shouldReturn400_whenInvalidStatus() throws Exception {
        when(tripService.setItemStatus(eq(1L), eq("INVALID"), eq(1L)))
                .thenThrow(new IllegalArgumentException("Invalid status: INVALID"));

        mockMvc.perform(put("/api/trips/itinerary/1/status").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"INVALID\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Invalid status: INVALID"));
    }

    @Test
    void setItemStatus_shouldReturn403_whenNotOwner() throws Exception {
        when(tripService.setItemStatus(eq(1L), eq("CONFIRMED"), eq(1L)))
                .thenThrow(new IllegalStateException("Only the trip owner can change item status"));

        mockMvc.perform(put("/api/trips/itinerary/1/status").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CONFIRMED\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void setItemStatus_shouldReturn403_whenNotMember() throws Exception {
        when(tripService.setItemStatus(eq(1L), eq("CONFIRMED"), eq(1L)))
                .thenThrow(new IllegalStateException("Not a member of this trip"));

        mockMvc.perform(put("/api/trips/itinerary/1/status").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"CONFIRMED\"}"))
                .andExpect(status().isForbidden());
    }

    // --- Expenses ---

    @Test
    void getExpenses_shouldReturn401_whenUnauthenticated() throws Exception {
        mockMvc.perform(get("/api/trips/1/expenses"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void getExpenses_shouldReturn200_whenMember() throws Exception {
        TripMember member = TripMember.builder().id(1L).role("EDITOR").build();
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L)).thenReturn(Optional.of(member));
        when(expenseService.getBalances(1L)).thenReturn(Map.of("total", BigDecimal.ZERO));

        mockMvc.perform(get("/api/trips/1/expenses").session(authenticatedSession()))
                .andExpect(status().isOk());
    }

    @Test
    void getExpenses_shouldReturn403_whenNotMember() throws Exception {
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/trips/1/expenses").session(authenticatedSession()))
                .andExpect(status().isForbidden());
    }

    @Test
    void addExpense_shouldReturn200() throws Exception {
        Expense expense = Expense.builder().id(1L).amount(new BigDecimal("50")).currency("USD").category("Food").build();
        when(expenseService.addExpense(any(), any(), any(), any(), any(), any(), any(), any(), any())).thenReturn(expense);

        mockMvc.perform(post("/api/trips/1/expenses").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paidById\":1,\"amount\":\"50\",\"currency\":\"USD\",\"category\":\"Food\",\"description\":\"Lunch\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void addExpense_shouldReturn400_whenInvalid() throws Exception {
        when(expenseService.addExpense(any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenThrow(new IllegalArgumentException("Amount must be positive"));

        mockMvc.perform(post("/api/trips/1/expenses").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paidById\":1,\"amount\":\"-5\",\"currency\":\"USD\",\"category\":\"Food\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Amount must be positive"));
    }

    @Test
    void addExpense_shouldReturn403_whenViewerOrNotMember() throws Exception {
        when(expenseService.addExpense(any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenThrow(new IllegalStateException("Viewers cannot add expenses"));

        mockMvc.perform(post("/api/trips/1/expenses").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paidById\":1,\"amount\":\"50\",\"currency\":\"USD\",\"category\":\"Food\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void addExpense_shouldReturn401_whenUnauthenticated() throws Exception {
        mockMvc.perform(post("/api/trips/1/expenses")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paidById\":1,\"amount\":\"50\",\"currency\":\"USD\",\"category\":\"Food\"}"))
                .andExpect(status().isUnauthorized());
    }

    // --- Stops ---

    @Test
    void deleteStop_shouldReturn401_whenUnauthenticated() throws Exception {
        mockMvc.perform(delete("/api/trips/itinerary/1"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void deleteStop_shouldReturn200_whenAuthenticated() throws Exception {
        Trip trip = Trip.builder().id(1L).city("Tokyo").build();
        ItineraryStop stop = ItineraryStop.builder().id(1L).trip(trip).build();
        when(itineraryStopRepository.findById(1L)).thenReturn(Optional.of(stop));
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L))
                .thenReturn(Optional.of(TripMember.builder().id(1L).role("EDITOR").build()));

        mockMvc.perform(delete("/api/trips/itinerary/1").session(authenticatedSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Deleted"));
    }

    @Test
    void deleteStop_shouldReturn403_whenNotMember() throws Exception {
        Trip trip = Trip.builder().id(1L).city("Tokyo").build();
        ItineraryStop stop = ItineraryStop.builder().id(1L).trip(trip).build();
        when(itineraryStopRepository.findById(1L)).thenReturn(Optional.of(stop));
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L)).thenReturn(Optional.empty());

        mockMvc.perform(delete("/api/trips/itinerary/1").session(authenticatedSession()))
                .andExpect(status().isForbidden());
    }

    @Test
    void updateStop_shouldReturn401_whenUnauthenticated() throws Exception {
        mockMvc.perform(put("/api/trips/itinerary/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Updated\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void updateStop_shouldReturn200_whenAuthenticated() throws Exception {
        Trip trip = Trip.builder().id(1L).city("Tokyo").build();
        ItineraryStop stop = ItineraryStop.builder().id(1L).name("Updated").trip(trip).build();
        when(itineraryStopRepository.findById(1L)).thenReturn(Optional.of(stop));
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L))
                .thenReturn(Optional.of(TripMember.builder().id(1L).role("EDITOR").build()));
        when(tripService.updateStop(any(), any(), any(), any(), any(), any(), any(), any())).thenReturn(stop);

        mockMvc.perform(put("/api/trips/itinerary/1").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Updated\",\"time\":\"10:00\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void updateStop_shouldReturn403_whenNotMember() throws Exception {
        Trip trip = Trip.builder().id(1L).city("Tokyo").build();
        ItineraryStop stop = ItineraryStop.builder().id(1L).trip(trip).build();
        when(itineraryStopRepository.findById(1L)).thenReturn(Optional.of(stop));
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L)).thenReturn(Optional.empty());

        mockMvc.perform(put("/api/trips/itinerary/1").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Hacked\",\"time\":\"10:00\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void toggleOwed_shouldReturn401_whenUnauthenticated() throws Exception {
        mockMvc.perform(post("/api/trips/1/toggle-owed"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void toggleOwed_shouldReturn200_whenAuthenticated() throws Exception {
        Trip trip = Trip.builder().id(1L).city("Tokyo").owedCleared(true).build();
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L))
                .thenReturn(Optional.of(TripMember.builder().id(1L).role("EDITOR").build()));
        when(tripService.toggleOwedCleared(1L)).thenReturn(trip);

        mockMvc.perform(post("/api/trips/1/toggle-owed").session(authenticatedSession()))
                .andExpect(status().isOk());
    }

    @Test
    void toggleOwed_shouldReturn403_whenNotMember() throws Exception {
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L)).thenReturn(Optional.empty());

        mockMvc.perform(post("/api/trips/1/toggle-owed").session(authenticatedSession()))
                .andExpect(status().isForbidden());
    }

    @Test
    void generateItinerary_shouldReturn401_whenUnauthenticated() throws Exception {
        mockMvc.perform(post("/api/trips/1/itinerary/generate")
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void generateItinerary_shouldReturn200_whenAuthenticated() throws Exception {
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L))
                .thenReturn(Optional.of(TripMember.builder().id(1L).role("EDITOR").build()));
        when(tripService.generateItinerary(1L)).thenReturn(List.of());

        mockMvc.perform(post("/api/trips/1/itinerary/generate").session(authenticatedSession()))
                .andExpect(status().isOk());
    }

    @Test
    void generateItinerary_shouldReturn403_whenNotMember() throws Exception {
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L)).thenReturn(Optional.empty());

        mockMvc.perform(post("/api/trips/1/itinerary/generate").session(authenticatedSession()))
                .andExpect(status().isForbidden());
    }

    // --- Propose Activity ---

    @Test
    void proposeActivity_shouldReturn200() throws Exception {
        ItineraryStop stop = ItineraryStop.builder().id(1L).name("Beach").build();
        when(tripService.proposeActivity(any(), any(), anyInt(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(stop);

        mockMvc.perform(post("/api/trips/1/itinerary/propose").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dayNumber\":\"1\",\"name\":\"Beach\",\"time\":\"09:00\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Beach"));
    }

    @Test
    void proposeActivity_shouldReturn403_whenNotMember() throws Exception {
        when(tripService.proposeActivity(any(), any(), anyInt(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenThrow(new IllegalStateException("Not a member of this trip"));

        mockMvc.perform(post("/api/trips/1/itinerary/propose").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dayNumber\":\"1\",\"name\":\"Beach\",\"time\":\"09:00\"}"))
                .andExpect(status().isForbidden());
    }

    // --- Members ---

    @Test
    void invite_shouldReturn200() throws Exception {
        Invitation inv = Invitation.builder().id(1L).email("bob@test.com").status("PENDING").build();
        Trip trip = Trip.builder().id(1L).city("Tokyo").title("Tokyo trip").groupSize(5).build();
        TripDetailResponse detail = TripDetailResponse.builder()
                .trip(trip).itinerary(List.of())
                .members(List.of(TripDetailResponse.MemberInfo.builder().userId(1L).name("Alice").role("OWNER").build()))
                .inspirations(List.of()).budgetItems(List.of())
                .invitations(List.of()).legs(List.of())
                .build();
        when(tripService.getTripDetail(1L, 1L)).thenReturn(detail);
        when(tripService.inviteFriend(any(), any(), any(), any())).thenReturn(inv);

        mockMvc.perform(post("/api/trips/1/invite").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"bob@test.com\",\"role\":\"EDITOR\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value("bob@test.com"));
    }

    @Test
    void invite_shouldReturn400_whenEmailBlank() throws Exception {
        mockMvc.perform(post("/api/trips/1/invite").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"\"}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void changeRole_shouldReturn200() throws Exception {
        TripMember m = TripMember.builder().id(1L).role("VIEWER").build();
        when(membershipService.changeRole(any(), any(), any(), any())).thenReturn(m);

        mockMvc.perform(put("/api/trips/1/members/2/role").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"role\":\"VIEWER\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void removeMember_shouldReturn200() throws Exception {
        mockMvc.perform(delete("/api/trips/1/members/2").session(authenticatedSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Member removed"));
    }

    @Test
    void transferOwnership_shouldReturn200() throws Exception {
        mockMvc.perform(post("/api/trips/1/transfer-ownership").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"newOwnerId\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Ownership transferred"));
    }

    @Test
    void leaveTrip_shouldReturn200() throws Exception {
        mockMvc.perform(post("/api/trips/1/leave").session(authenticatedSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Left trip"));
    }

    @Test
    void revokeInvitation_shouldReturn200() throws Exception {
        mockMvc.perform(delete("/api/trips/invitations/1").session(authenticatedSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Invitation revoked"));
    }

    // --- Invitations ---

    @Test
    void getPendingInvitations_shouldReturn200() throws Exception {
        User user = User.builder().id(1L).name("Alice").email("alice@test.com").build();
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(invitationRepository.findByEmail("alice@test.com")).thenReturn(List.of());

        mockMvc.perform(get("/api/trips/invitations/pending").session(authenticatedSession()))
                .andExpect(status().isOk());
    }

    @Test
    void acceptInvitation_shouldReturn200() throws Exception {
        User user = User.builder().id(1L).name("Alice").email("alice@test.com").build();
        Trip trip = Trip.builder().id(1L).city("Tokyo").build();
        Invitation inv = Invitation.builder().id(1L).trip(trip).email("alice@test.com").role("EDITOR").status("PENDING").build();
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(invitationRepository.findById(1L)).thenReturn(Optional.of(inv));
        when(tripMemberRepository.existsByTripIdAndUserId(1L, 1L)).thenReturn(false);

        mockMvc.perform(post("/api/trips/invitations/1/accept").session(authenticatedSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Invitation accepted"));
    }

    @Test
    void declineInvitation_shouldReturn200() throws Exception {
        User user = User.builder().id(1L).name("Alice").email("alice@test.com").build();
        Trip trip = Trip.builder().id(1L).city("Tokyo").build();
        Invitation inv = Invitation.builder().id(1L).trip(trip).email("alice@test.com").status("PENDING").build();
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(invitationRepository.findById(1L)).thenReturn(Optional.of(inv));

        mockMvc.perform(post("/api/trips/invitations/1/decline").session(authenticatedSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Invitation declined"));
    }

    @Test
    void acceptInvitation_shouldReturn403_whenWrongUser() throws Exception {
        User user = User.builder().id(1L).name("Alice").email("alice@test.com").build();
        Trip trip = Trip.builder().id(1L).city("Tokyo").build();
        Invitation inv = Invitation.builder().id(1L).trip(trip).email("bob@test.com").status("PENDING").build();
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(invitationRepository.findById(1L)).thenReturn(Optional.of(inv));

        mockMvc.perform(post("/api/trips/invitations/1/accept").session(authenticatedSession()))
                .andExpect(status().isForbidden());
    }

    // --- Expenses CRUD ---

    @Test
    void deleteExpense_shouldReturn200() throws Exception {
        mockMvc.perform(delete("/api/trips/expenses/1").session(authenticatedSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Expense deleted"));
    }

    @Test
    void deleteExpense_shouldReturn401_whenUnauthenticated() throws Exception {
        mockMvc.perform(delete("/api/trips/expenses/1"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void deleteExpense_shouldReturn403_whenNotMember() throws Exception {
        doThrow(new IllegalStateException("Not a member of this trip"))
                .when(expenseService).deleteExpense(1L, 1L);

        mockMvc.perform(delete("/api/trips/expenses/1").session(authenticatedSession()))
                .andExpect(status().isForbidden());
    }

    @Test
    void settleShare_shouldReturn200() throws Exception {
        mockMvc.perform(post("/api/trips/expenses/shares/1/settle").session(authenticatedSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Settled"));
    }

    @Test
    void settleShare_shouldReturn401_whenUnauthenticated() throws Exception {
        mockMvc.perform(post("/api/trips/expenses/shares/1/settle"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void settleShare_shouldReturn403_whenNotMember() throws Exception {
        doThrow(new IllegalStateException("Not a member of this trip"))
                .when(expenseService).settleShare(1L, 1L);

        mockMvc.perform(post("/api/trips/expenses/shares/1/settle").session(authenticatedSession()))
                .andExpect(status().isForbidden());
    }

    // --- Calendar ---

    @Test
    void exportCalendar_shouldReturnIcs() throws Exception {
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L))
                .thenReturn(Optional.of(TripMember.builder().id(1L).role("VIEWER").build()));
        when(calendarService.generateIcs(1L, null)).thenReturn("BEGIN:VCALENDAR\r\nEND:VCALENDAR\r\n");

        mockMvc.perform(get("/api/trips/1/calendar").session(authenticatedSession()))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "text/calendar"));
    }

    @Test
    void exportCalendar_shouldReturn401_whenUnauthenticated() throws Exception {
        mockMvc.perform(get("/api/trips/1/calendar"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void exportCalendar_shouldReturn403_whenNotMember() throws Exception {
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/trips/1/calendar").session(authenticatedSession()))
                .andExpect(status().isForbidden());
    }

    // --- AI ---

    @Test
    void aiStatus_shouldReturnAvailability() throws Exception {
        when(geminiService.isAvailable()).thenReturn(false);
        when(geminiService.getProvider()).thenReturn("gemini");
        when(geminiService.isGeminiAvailable()).thenReturn(false);
        when(geminiService.isGroqAvailable()).thenReturn(false);

        mockMvc.perform(get("/api/trips/ai/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(false));
    }

    @Test
    void setAiProvider_shouldReturn200() throws Exception {
        when(geminiService.getProvider()).thenReturn("groq");
        when(geminiService.isAvailable()).thenReturn(true);

        mockMvc.perform(put("/api/trips/ai/provider").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"provider\":\"groq\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.provider").value("groq"));
    }

    // --- Chat ---

    @Test
    void getChat_shouldReturn200() throws Exception {
        when(chatMessageRepository.findByTripIdOrderByCreatedAtAsc(1L)).thenReturn(List.of());

        mockMvc.perform(get("/api/trips/1/chat").session(authenticatedSession()))
                .andExpect(status().isOk());
    }

    @Test
    void getChat_shouldReturn401_whenUnauthenticated() throws Exception {
        mockMvc.perform(get("/api/trips/1/chat"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void sendChat_shouldReturn200() throws Exception {
        User user = User.builder().id(1L).name("Alice").email("alice@test.com").build();
        Trip trip = Trip.builder().id(1L).city("Tokyo").build();
        TripDetailResponse detail = TripDetailResponse.builder()
                .trip(trip).itinerary(List.of()).members(List.of())
                .inspirations(List.of()).budgetItems(List.of())
                .invitations(List.of()).legs(List.of())
                .build();
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(tripService.getTripDetail(1L, 1L)).thenReturn(detail);
        ChatMessage msg = ChatMessage.builder().id(1L).content("Hello").senderId(1L).senderName("Alice").build();
        when(chatMessageRepository.save(any())).thenReturn(msg);
        when(tripMemberRepository.findByTripId(1L)).thenReturn(List.of());

        mockMvc.perform(post("/api/trips/1/chat").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"Hello\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void sendChat_shouldReturn400_whenEmpty() throws Exception {
        mockMvc.perform(post("/api/trips/1/chat").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"\"}"))
                .andExpect(status().isBadRequest());
    }

    // --- Itinerary ---

    @Test
    void getItinerary_shouldReturn200() throws Exception {
        when(tripService.getItinerary(1L, 1)).thenReturn(List.of());

        mockMvc.perform(get("/api/trips/1/itinerary?day=1"))
                .andExpect(status().isOk());
    }

    @Test
    void getInspirationHistory_shouldReturn200() throws Exception {
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L))
                .thenReturn(Optional.of(TripMember.builder().id(1L).role("VIEWER").build()));
        when(tripService.getInspirationHistory(1L)).thenReturn(List.of());

        mockMvc.perform(get("/api/trips/1/inspirations/history").session(authenticatedSession()))
                .andExpect(status().isOk());
    }

    @Test
    void getInspirationHistory_shouldReturn403_whenNotMember() throws Exception {
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/trips/1/inspirations/history").session(authenticatedSession()))
                .andExpect(status().isForbidden());
    }

    @Test
    void getInspirationHistory_shouldReturn401_whenUnauthenticated() throws Exception {
        mockMvc.perform(get("/api/trips/1/inspirations/history"))
                .andExpect(status().isUnauthorized());
    }

    // --- Inspirations ---

    @Test
    void addInspiration_shouldReturn200() throws Exception {
        Inspiration insp = Inspiration.builder().id(1L).type("TEXT").content("Beach").build();
        when(tripService.addInspiration(any(), any(), any(), any(), any())).thenReturn(insp);

        mockMvc.perform(post("/api/trips/1/inspirations").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"TEXT\",\"content\":\"Beach\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void addInspiration_shouldReturn401_whenUnauthenticated() throws Exception {
        mockMvc.perform(post("/api/trips/1/inspirations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"TEXT\",\"content\":\"Beach\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void addInspiration_shouldReturn403_whenViewer() throws Exception {
        TripMember viewer = TripMember.builder().id(1L).role("VIEWER").build();
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L)).thenReturn(Optional.of(viewer));

        mockMvc.perform(post("/api/trips/1/inspirations").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"TEXT\",\"content\":\"Beach\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void smartAddInspiration_shouldReturn200() throws Exception {
        when(tripService.smartAddInspiration(any(), any(), any(), any(), any()))
                .thenReturn(Map.of("aiAvailable", true, "generatedStops", List.of()));

        mockMvc.perform(post("/api/trips/1/inspirations/smart").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"TEXT\",\"content\":\"Beach\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void smartAddInspiration_shouldReturn503_whenOverloaded() throws Exception {
        when(tripService.smartAddInspiration(any(), any(), any(), any(), any()))
                .thenThrow(new GeminiOverloadedException("AI busy"));

        mockMvc.perform(post("/api/trips/1/inspirations/smart").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"TEXT\",\"content\":\"Beach\"}"))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void smartAddInspiration_shouldReturn401_whenUnauthenticated() throws Exception {
        mockMvc.perform(post("/api/trips/1/inspirations/smart")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"TEXT\",\"content\":\"Beach\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void deleteInspiration_shouldReturn200() throws Exception {
        mockMvc.perform(delete("/api/trips/1/inspirations/5").session(authenticatedSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Inspiration deleted"));
    }

    @Test
    void deleteInspiration_shouldReturn401_whenUnauthenticated() throws Exception {
        mockMvc.perform(delete("/api/trips/1/inspirations/5"))
                .andExpect(status().isUnauthorized());
    }

    // --- Process All Inspirations ---

    @Test
    void processAllInspirations_shouldReturn200() throws Exception {
        when(tripService.processAllInspirations(1L)).thenReturn(Map.of("generatedStops", List.of()));

        mockMvc.perform(post("/api/trips/1/inspirations/process-all").session(authenticatedSession()))
                .andExpect(status().isOk());
    }

    @Test
    void processAllInspirations_shouldReturn503_whenOverloaded() throws Exception {
        when(tripService.processAllInspirations(1L)).thenThrow(new GeminiOverloadedException("AI busy"));

        mockMvc.perform(post("/api/trips/1/inspirations/process-all").session(authenticatedSession()))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void processAllInspirations_shouldReturn401_whenUnauthenticated() throws Exception {
        mockMvc.perform(post("/api/trips/1/inspirations/process-all"))
                .andExpect(status().isUnauthorized());
    }

    // --- Add Stops Batch ---

    @Test
    void addStopsBatch_shouldReturn200() throws Exception {
        ItineraryStop stop = ItineraryStop.builder().id(1L).name("Activity").build();
        when(tripService.addStopsBatch(any(), any(), any())).thenReturn(List.of(stop));

        mockMvc.perform(post("/api/trips/1/itinerary/add-batch").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[{\"name\":\"Activity\",\"dayNumber\":1,\"time\":\"09:00\"}]"))
                .andExpect(status().isOk());
    }

    @Test
    void addStopsBatch_shouldReturn401_whenUnauthenticated() throws Exception {
        mockMvc.perform(post("/api/trips/1/itinerary/add-batch")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("[{\"name\":\"Activity\"}]"))
                .andExpect(status().isUnauthorized());
    }

    // --- Fill Day ---

    @Test
    void fillDay_shouldReturn200() throws Exception {
        when(tripService.fillDay(1L, 1, "museums")).thenReturn(List.of());

        mockMvc.perform(post("/api/trips/1/itinerary/fill-day").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dayNumber\":\"1\",\"hint\":\"museums\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void fillDay_shouldReturn503_whenOverloaded() throws Exception {
        when(tripService.fillDay(eq(1L), eq(1), any())).thenThrow(new GeminiOverloadedException("AI busy"));

        mockMvc.perform(post("/api/trips/1/itinerary/fill-day").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dayNumber\":\"1\"}"))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void fillDay_shouldReturn401_whenUnauthenticated() throws Exception {
        mockMvc.perform(post("/api/trips/1/itinerary/fill-day")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dayNumber\":\"1\"}"))
                .andExpect(status().isUnauthorized());
    }

    // --- Replace Item ---

    @Test
    void replaceItineraryItem_shouldReturn200() throws Exception {
        ItineraryStop stop = ItineraryStop.builder().id(1L).name("Replaced").build();
        when(tripService.replaceItineraryItem(any(), any(), any(), any())).thenReturn(stop);

        mockMvc.perform(post("/api/trips/1/itinerary/1/replace").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"hint\":\"something fun\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void replaceItineraryItem_shouldReturn503_whenOverloaded() throws Exception {
        when(tripService.replaceItineraryItem(any(), any(), any(), any()))
                .thenThrow(new GeminiOverloadedException("AI busy"));

        mockMvc.perform(post("/api/trips/1/itinerary/1/replace").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"hint\":\"something fun\"}"))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void replaceItineraryItem_shouldReturn400_whenFails() throws Exception {
        when(tripService.replaceItineraryItem(any(), any(), any(), any()))
                .thenThrow(new IllegalArgumentException("Could not generate replacement"));

        mockMvc.perform(post("/api/trips/1/itinerary/1/replace").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"hint\":\"something fun\"}"))
                .andExpect(status().isBadRequest());
    }

    // --- Suggest Replacement ---

    @Test
    void suggestReplacement_shouldReturn200() throws Exception {
        when(tripService.suggestReplacementWithoutSave(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(Map.of("name", "New Activity"));

        mockMvc.perform(post("/api/trips/1/itinerary/suggest-replacement").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Old\",\"category\":\"ACTIVITY\",\"time\":\"10:00\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void suggestReplacement_shouldReturn503_whenOverloaded() throws Exception {
        when(tripService.suggestReplacementWithoutSave(any(), any(), any(), any(), any(), any(), any()))
                .thenThrow(new GeminiOverloadedException("AI busy"));

        mockMvc.perform(post("/api/trips/1/itinerary/suggest-replacement").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Old\"}"))
                .andExpect(status().isServiceUnavailable());
    }

    // --- Travel Tips ---

    @Test
    void getTravelTips_shouldReturn200() throws Exception {
        Trip trip = Trip.builder().id(1L).city("Tokyo").country("Japan").build();
        TripDetailResponse detail = TripDetailResponse.builder()
                .trip(trip).itinerary(List.of()).members(List.of())
                .inspirations(List.of()).budgetItems(List.of())
                .invitations(List.of()).legs(List.of()).build();
        when(tripService.getTripDetail(1L, 1L)).thenReturn(detail);
        when(geminiService.generateTravelTips("Tokyo", "Japan")).thenReturn("{\"visa\":\"info\"}");

        mockMvc.perform(post("/api/trips/1/travel-tips").session(authenticatedSession()))
                .andExpect(status().isOk());
    }

    @Test
    void getTravelTips_shouldReturn503_whenAiNull() throws Exception {
        Trip trip = Trip.builder().id(1L).city("Tokyo").country("Japan").build();
        TripDetailResponse detail = TripDetailResponse.builder()
                .trip(trip).itinerary(List.of()).members(List.of())
                .inspirations(List.of()).budgetItems(List.of())
                .invitations(List.of()).legs(List.of()).build();
        when(tripService.getTripDetail(1L, 1L)).thenReturn(detail);
        when(geminiService.generateTravelTips("Tokyo", "Japan")).thenReturn(null);

        mockMvc.perform(post("/api/trips/1/travel-tips").session(authenticatedSession()))
                .andExpect(status().isServiceUnavailable());
    }

    @Test
    void getTravelTips_shouldReturn401_whenUnauthenticated() throws Exception {
        mockMvc.perform(post("/api/trips/1/travel-tips"))
                .andExpect(status().isUnauthorized());
    }

    // --- Clear History ---

    @Test
    void clearInspirationHistory_shouldReturn200() throws Exception {
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L))
                .thenReturn(Optional.of(TripMember.builder().id(1L).role("EDITOR").build()));

        mockMvc.perform(post("/api/trips/inspirations/clear-history").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tripId\":\"1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("History cleared"));
    }

    @Test
    void clearInspirationHistory_shouldReturn401_whenUnauthenticated() throws Exception {
        mockMvc.perform(post("/api/trips/inspirations/clear-history")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tripId\":\"1\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void clearInspirationHistory_shouldReturn403_whenNotMember() throws Exception {
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L)).thenReturn(Optional.empty());

        mockMvc.perform(post("/api/trips/inspirations/clear-history").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"tripId\":\"1\"}"))
                .andExpect(status().isForbidden());
    }

    // --- Scrape Link ---

    @Test
    void scrapeLink_shouldReturn401_whenUnauthenticated() throws Exception {
        mockMvc.perform(post("/api/trips/scrape-link")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"https://example.com\"}"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void scrapeLink_shouldReturn400_whenNoUrl() throws Exception {
        mockMvc.perform(post("/api/trips/scrape-link").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":\"\"}"))
                .andExpect(status().isBadRequest());
    }

    // --- Edit Trip with Legs ---

    @Test
    void editTrip_shouldHandleLegs() throws Exception {
        Trip trip = Trip.builder().id(1L).city("Tokyo").title("Trip").build();
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L))
                .thenReturn(Optional.of(TripMember.builder().id(1L).role("EDITOR").build()));
        when(tripService.editTrip(any(), any(), any(), any(), any(), any(), any(), any(), any(), any(), any())).thenReturn(trip);

        mockMvc.perform(put("/api/trips/1").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"city\":\"Tokyo\",\"legs\":[{\"city\":\"Tokyo\",\"startDay\":1,\"endDay\":3}]}"))
                .andExpect(status().isOk());
    }

    // --- Add Expense with splitAmong ---

    @Test
    void addExpense_withSplitAmongList_shouldReturn200() throws Exception {
        Expense expense = Expense.builder().id(1L).amount(new BigDecimal("50")).currency("USD").category("Food").build();
        when(expenseService.addExpense(any(), any(), any(), any(), any(), any(), any(), any(), any())).thenReturn(expense);

        mockMvc.perform(post("/api/trips/1/expenses").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paidById\":1,\"amount\":\"50\",\"currency\":\"USD\",\"category\":\"Food\",\"splitAmong\":[1,2]}"))
                .andExpect(status().isOk());
    }

    @Test
    void addExpense_withCustomShares_shouldReturn200() throws Exception {
        Expense expense = Expense.builder().id(1L).amount(new BigDecimal("100")).currency("USD").category("Hotel").build();
        when(expenseService.addExpense(any(), any(), any(), any(), any(), any(), any(), any(), any())).thenReturn(expense);

        mockMvc.perform(post("/api/trips/1/expenses").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paidById\":1,\"amount\":\"100\",\"currency\":\"USD\",\"category\":\"Hotel\",\"customShares\":[{\"userId\":1,\"amount\":\"60\"},{\"userId\":2,\"amount\":\"40\"}]}"))
                .andExpect(status().isOk());
    }

    // --- Propose Activity with optional fields ---

    @Test
    void proposeActivity_withAllFields_shouldReturn200() throws Exception {
        ItineraryStop stop = ItineraryStop.builder().id(1L).name("Museum").build();
        when(tripService.proposeActivity(any(), any(), anyInt(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(stop);

        mockMvc.perform(post("/api/trips/1/itinerary/propose").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dayNumber\":\"1\",\"name\":\"Museum\",\"time\":\"09:00\",\"duration\":\"90\",\"estimatedCostPerPerson\":\"25.0\",\"latitude\":\"-33.85\",\"longitude\":\"151.21\",\"category\":\"ACTIVITY\"}"))
                .andExpect(status().isOk());
    }

    @Test
    void proposeActivity_shouldReturn401_whenUnauthenticated() throws Exception {
        mockMvc.perform(post("/api/trips/1/itinerary/propose")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dayNumber\":\"1\",\"name\":\"Beach\",\"time\":\"09:00\"}"))
                .andExpect(status().isUnauthorized());
    }

    // --- Chat with mentions ---

    @Test
    void sendChat_withMention_shouldNotify() throws Exception {
        User user = User.builder().id(1L).name("Alice").email("alice@test.com").build();
        User bob = User.builder().id(2L).name("Bob").email("bob@test.com").build();
        Trip trip = Trip.builder().id(1L).city("Tokyo").build();
        TripDetailResponse detail = TripDetailResponse.builder()
                .trip(trip).itinerary(List.of()).members(List.of())
                .inspirations(List.of()).budgetItems(List.of())
                .invitations(List.of()).legs(List.of()).build();
        when(userRepository.findById(1L)).thenReturn(Optional.of(user));
        when(tripService.getTripDetail(1L, 1L)).thenReturn(detail);
        ChatMessage msg = ChatMessage.builder().id(1L).content("Hey @Bob").senderId(1L).senderName("Alice").build();
        when(chatMessageRepository.save(any())).thenReturn(msg);
        TripMember bobMember = TripMember.builder().id(2L).user(bob).build();
        when(tripMemberRepository.findByTripId(1L)).thenReturn(List.of(bobMember));

        mockMvc.perform(post("/api/trips/1/chat").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"content\":\"Hey @Bob\"}"))
                .andExpect(status().isOk());

        verify(notificationService).notifyUser(eq(bob), eq(trip), eq("CHAT_MENTION"), any());
    }

    // --- Chat messages with sender info ---

    @Test
    void getChat_shouldPopulateSenderInfo() throws Exception {
        User sender = User.builder().id(1L).name("Alice").profilePicture("pic.jpg").avatarColor("#fff").build();
        ChatMessage msg = ChatMessage.builder().id(1L).content("Hello").senderId(1L).senderName("Alice").build();
        when(chatMessageRepository.findByTripIdOrderByCreatedAtAsc(1L)).thenReturn(List.of(msg));
        when(userRepository.findById(1L)).thenReturn(Optional.of(sender));

        mockMvc.perform(get("/api/trips/1/chat").session(authenticatedSession()))
                .andExpect(status().isOk());
    }

    // --- Weather ---

    @Test
    void getWeather_shouldReturn401_whenUnauthenticated() throws Exception {
        mockMvc.perform(get("/api/trips/1/weather"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void getWeather_shouldReturn403_whenNotMember() throws Exception {
        when(tripService.getTripDetail(1L, 1L)).thenThrow(new IllegalStateException("Not a member"));

        mockMvc.perform(get("/api/trips/1/weather").session(authenticatedSession()))
                .andExpect(status().isForbidden());
    }

    @Test
    void getWeather_shouldReturnUnavailable_whenNoDates() throws Exception {
        Trip trip = Trip.builder().id(1L).city("Tokyo").build();
        TripDetailResponse detail = TripDetailResponse.builder()
                .trip(trip).itinerary(List.of()).members(List.of())
                .inspirations(List.of()).budgetItems(List.of())
                .invitations(List.of()).legs(List.of()).build();
        when(tripService.getTripDetail(1L, 1L)).thenReturn(detail);

        mockMvc.perform(get("/api/trips/1/weather").session(authenticatedSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(false))
                .andExpect(jsonPath("$.reason").value("Set specific start and end dates to see weather forecasts"));
    }

    @Test
    void getWeather_shouldReturnUnavailable_whenNullStartDate() throws Exception {
        Trip trip = Trip.builder().id(1L).city("Tokyo").rawEndDate("2024-12-31").build();
        TripDetailResponse detail = TripDetailResponse.builder()
                .trip(trip).itinerary(List.of()).members(List.of())
                .inspirations(List.of()).budgetItems(List.of())
                .invitations(List.of()).legs(List.of()).build();
        when(tripService.getTripDetail(1L, 1L)).thenReturn(detail);

        mockMvc.perform(get("/api/trips/1/weather").session(authenticatedSession()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.available").value(false));
    }

    @SuppressWarnings("unchecked")
    @Test
    void getWeather_shouldReturnLocationNotFound_whenGeocodingEmpty() throws Exception {
        Trip trip = Trip.builder().id(1L).city("Tokyo")
                .rawStartDate(LocalDate.now().plusDays(1).toString())
                .rawEndDate(LocalDate.now().plusDays(3).toString()).build();
        TripDetailResponse detail = TripDetailResponse.builder()
                .trip(trip).itinerary(List.of()).members(List.of())
                .inspirations(List.of()).budgetItems(List.of())
                .invitations(List.of()).legs(List.of()).build();
        when(tripService.getTripDetail(1L, 1L)).thenReturn(detail);

        HttpClient mockClient = mock(HttpClient.class);
        HttpResponse<String> geoResponse = mock(HttpResponse.class);
        when(geoResponse.body()).thenReturn("{\"results\":[]}");
        when(mockClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(geoResponse);

        try (MockedStatic<HttpClient> httpMock = mockStatic(HttpClient.class)) {
            httpMock.when(HttpClient::newHttpClient).thenReturn(mockClient);

            mockMvc.perform(get("/api/trips/1/weather").session(authenticatedSession()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.available").value(false))
                    .andExpect(jsonPath("$.reason").value("Could not find location"));
        }
    }

    @SuppressWarnings("unchecked")
    @Test
    void getWeather_shouldReturnLocationNotFound_whenGeocodingNullResults() throws Exception {
        Trip trip = Trip.builder().id(1L).city("Tokyo")
                .rawStartDate(LocalDate.now().plusDays(1).toString())
                .rawEndDate(LocalDate.now().plusDays(3).toString()).build();
        TripDetailResponse detail = TripDetailResponse.builder()
                .trip(trip).itinerary(List.of()).members(List.of())
                .inspirations(List.of()).budgetItems(List.of())
                .invitations(List.of()).legs(List.of()).build();
        when(tripService.getTripDetail(1L, 1L)).thenReturn(detail);

        HttpClient mockClient = mock(HttpClient.class);
        HttpResponse<String> geoResponse = mock(HttpResponse.class);
        when(geoResponse.body()).thenReturn("{}");
        when(mockClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class))).thenReturn(geoResponse);

        try (MockedStatic<HttpClient> httpMock = mockStatic(HttpClient.class)) {
            httpMock.when(HttpClient::newHttpClient).thenReturn(mockClient);

            mockMvc.perform(get("/api/trips/1/weather").session(authenticatedSession()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.available").value(false))
                    .andExpect(jsonPath("$.reason").value("Could not find location"));
        }
    }

    @SuppressWarnings("unchecked")
    @Test
    void getWeather_shouldReturnForecast_whenFutureDates() throws Exception {
        String start = LocalDate.now().plusDays(1).toString();
        String end = LocalDate.now().plusDays(3).toString();
        Trip trip = Trip.builder().id(1L).city("Tokyo")
                .rawStartDate(start).rawEndDate(end).build();
        TripDetailResponse detail = TripDetailResponse.builder()
                .trip(trip).itinerary(List.of()).members(List.of())
                .inspirations(List.of()).budgetItems(List.of())
                .invitations(List.of()).legs(List.of()).build();
        when(tripService.getTripDetail(1L, 1L)).thenReturn(detail);

        HttpClient mockClient = mock(HttpClient.class);
        HttpResponse<String> geoResponse = mock(HttpResponse.class);
        when(geoResponse.body()).thenReturn("{\"results\":[{\"latitude\":35.68,\"longitude\":139.69}]}");

        HttpResponse<String> wxResponse = mock(HttpResponse.class);
        when(wxResponse.body()).thenReturn("{\"daily\":{\"time\":[\"" + start + "\"],\"temperature_2m_max\":[15.0],\"temperature_2m_min\":[5.0],\"precipitation_probability_max\":[20],\"weathercode\":[1]}}");

        when(mockClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(geoResponse)
                .thenReturn(wxResponse);

        try (MockedStatic<HttpClient> httpMock = mockStatic(HttpClient.class)) {
            httpMock.when(HttpClient::newHttpClient).thenReturn(mockClient);

            mockMvc.perform(get("/api/trips/1/weather").session(authenticatedSession()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.available").value(true))
                    .andExpect(jsonPath("$.daily.time[0]").value(start));
        }
    }

    @SuppressWarnings("unchecked")
    @Test
    void getWeather_shouldReturnHistoricalData_whenPastDates() throws Exception {
        String start = LocalDate.now().minusDays(5).toString();
        String end = LocalDate.now().minusDays(2).toString();
        Trip trip = Trip.builder().id(1L).city("Tokyo")
                .rawStartDate(start).rawEndDate(end).build();
        TripDetailResponse detail = TripDetailResponse.builder()
                .trip(trip).itinerary(List.of()).members(List.of())
                .inspirations(List.of()).budgetItems(List.of())
                .invitations(List.of()).legs(List.of()).build();
        when(tripService.getTripDetail(1L, 1L)).thenReturn(detail);

        HttpClient mockClient = mock(HttpClient.class);
        HttpResponse<String> geoResponse = mock(HttpResponse.class);
        when(geoResponse.body()).thenReturn("{\"results\":[{\"latitude\":35.68,\"longitude\":139.69}]}");

        HttpResponse<String> histResponse = mock(HttpResponse.class);
        when(histResponse.body()).thenReturn("{\"daily\":{\"time\":[\"" + start + "\"],\"temperature_2m_max\":[12.0],\"temperature_2m_min\":[3.0],\"precipitation_sum\":[0],\"weather_code\":[0]}}");

        when(mockClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(geoResponse)
                .thenReturn(histResponse);

        try (MockedStatic<HttpClient> httpMock = mockStatic(HttpClient.class)) {
            httpMock.when(HttpClient::newHttpClient).thenReturn(mockClient);

            mockMvc.perform(get("/api/trips/1/weather").session(authenticatedSession()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.available").value(true));
        }
    }

    @SuppressWarnings("unchecked")
    @Test
    void getWeather_shouldCombineHistoricalAndForecast_whenTripSpansToday() throws Exception {
        String start = LocalDate.now().minusDays(2).toString();
        String end = LocalDate.now().plusDays(2).toString();
        Trip trip = Trip.builder().id(1L).city("Tokyo")
                .rawStartDate(start).rawEndDate(end).build();
        TripDetailResponse detail = TripDetailResponse.builder()
                .trip(trip).itinerary(List.of()).members(List.of())
                .inspirations(List.of()).budgetItems(List.of())
                .invitations(List.of()).legs(List.of()).build();
        when(tripService.getTripDetail(1L, 1L)).thenReturn(detail);

        HttpClient mockClient = mock(HttpClient.class);
        HttpResponse<String> geoResponse = mock(HttpResponse.class);
        when(geoResponse.body()).thenReturn("{\"results\":[{\"latitude\":35.68,\"longitude\":139.69}]}");

        HttpResponse<String> histResponse = mock(HttpResponse.class);
        when(histResponse.body()).thenReturn("{\"daily\":{\"time\":[\"" + start + "\"],\"temperature_2m_max\":[12.0],\"temperature_2m_min\":[3.0],\"precipitation_sum\":[0],\"weather_code\":[0]}}");

        HttpResponse<String> wxResponse = mock(HttpResponse.class);
        when(wxResponse.body()).thenReturn("{\"daily\":{\"time\":[\"" + LocalDate.now() + "\"],\"temperature_2m_max\":[15.0],\"temperature_2m_min\":[5.0],\"precipitation_probability_max\":[20],\"weathercode\":[1]}}");

        when(mockClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(geoResponse)
                .thenReturn(histResponse)
                .thenReturn(wxResponse);

        try (MockedStatic<HttpClient> httpMock = mockStatic(HttpClient.class)) {
            httpMock.when(HttpClient::newHttpClient).thenReturn(mockClient);

            mockMvc.perform(get("/api/trips/1/weather").session(authenticatedSession()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.available").value(true));
        }
    }

    @SuppressWarnings("unchecked")
    @Test
    void getWeather_shouldReturnUnavailable_whenNoWeatherData() throws Exception {
        String start = LocalDate.now().plusDays(30).toString();
        String end = LocalDate.now().plusDays(35).toString();
        Trip trip = Trip.builder().id(1L).city("Tokyo")
                .rawStartDate(start).rawEndDate(end).build();
        TripDetailResponse detail = TripDetailResponse.builder()
                .trip(trip).itinerary(List.of()).members(List.of())
                .inspirations(List.of()).budgetItems(List.of())
                .invitations(List.of()).legs(List.of()).build();
        when(tripService.getTripDetail(1L, 1L)).thenReturn(detail);

        HttpClient mockClient = mock(HttpClient.class);
        HttpResponse<String> geoResponse = mock(HttpResponse.class);
        when(geoResponse.body()).thenReturn("{\"results\":[{\"latitude\":35.68,\"longitude\":139.69}]}");
        when(mockClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(geoResponse);

        try (MockedStatic<HttpClient> httpMock = mockStatic(HttpClient.class)) {
            httpMock.when(HttpClient::newHttpClient).thenReturn(mockClient);

            mockMvc.perform(get("/api/trips/1/weather").session(authenticatedSession()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.available").value(false))
                    .andExpect(jsonPath("$.reason").value("No weather data available for these dates"));
        }
    }

    @SuppressWarnings("unchecked")
    @Test
    void getWeather_shouldHandleNullTemperatures() throws Exception {
        String start = LocalDate.now().plusDays(1).toString();
        Trip trip = Trip.builder().id(1L).city("Tokyo")
                .rawStartDate(start).rawEndDate(start).build();
        TripDetailResponse detail = TripDetailResponse.builder()
                .trip(trip).itinerary(List.of()).members(List.of())
                .inspirations(List.of()).budgetItems(List.of())
                .invitations(List.of()).legs(List.of()).build();
        when(tripService.getTripDetail(1L, 1L)).thenReturn(detail);

        HttpClient mockClient = mock(HttpClient.class);
        HttpResponse<String> geoResponse = mock(HttpResponse.class);
        when(geoResponse.body()).thenReturn("{\"results\":[{\"latitude\":35.68,\"longitude\":139.69}]}");

        HttpResponse<String> wxResponse = mock(HttpResponse.class);
        when(wxResponse.body()).thenReturn("{\"daily\":{\"time\":[\"" + start + "\"],\"temperature_2m_max\":[null],\"temperature_2m_min\":[null],\"precipitation_probability_max\":[null],\"weathercode\":[null]}}");

        when(mockClient.send(any(HttpRequest.class), any(HttpResponse.BodyHandler.class)))
                .thenReturn(geoResponse)
                .thenReturn(wxResponse);

        try (MockedStatic<HttpClient> httpMock = mockStatic(HttpClient.class)) {
            httpMock.when(HttpClient::newHttpClient).thenReturn(mockClient);

            mockMvc.perform(get("/api/trips/1/weather").session(authenticatedSession()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.available").value(true));
        }
    }

    // --- Scrape Link (additional) ---

    @Test
    void scrapeLink_shouldReturn400_whenNullUrl() throws Exception {
        mockMvc.perform(post("/api/trips/scrape-link").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"url\":null}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void scrapeLink_shouldReturnScrapedContent() throws Exception {
        org.jsoup.Connection mockConn = mock(org.jsoup.Connection.class);
        org.jsoup.nodes.Document mockDoc = mock(org.jsoup.nodes.Document.class);
        org.jsoup.nodes.Element metaEl = mock(org.jsoup.nodes.Element.class);
        org.jsoup.nodes.Element bodyEl = mock(org.jsoup.nodes.Element.class);

        when(mockConn.userAgent(anyString())).thenReturn(mockConn);
        when(mockConn.timeout(anyInt())).thenReturn(mockConn);
        when(mockConn.get()).thenReturn(mockDoc);
        when(mockDoc.title()).thenReturn("Tokyo Travel Guide");
        when(mockDoc.selectFirst("meta[name=description]")).thenReturn(metaEl);
        when(metaEl.attr("content")).thenReturn("A guide to Tokyo");
        when(mockDoc.body()).thenReturn(bodyEl);
        when(bodyEl.text()).thenReturn("Tokyo is a vibrant city...");

        try (MockedStatic<org.jsoup.Jsoup> jsoupMock = mockStatic(org.jsoup.Jsoup.class)) {
            jsoupMock.when(() -> org.jsoup.Jsoup.connect("https://example.com/tokyo")).thenReturn(mockConn);

            mockMvc.perform(post("/api/trips/scrape-link").session(authenticatedSession())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"url\":\"https://example.com/tokyo\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.title").value("Tokyo Travel Guide"))
                    .andExpect(jsonPath("$.description").value("A guide to Tokyo"))
                    .andExpect(jsonPath("$.text").value("Tokyo is a vibrant city..."));
        }
    }

    @Test
    void scrapeLink_shouldFallbackToOgDescription() throws Exception {
        org.jsoup.Connection mockConn = mock(org.jsoup.Connection.class);
        org.jsoup.nodes.Document mockDoc = mock(org.jsoup.nodes.Document.class);
        org.jsoup.nodes.Element ogEl = mock(org.jsoup.nodes.Element.class);
        org.jsoup.nodes.Element bodyEl = mock(org.jsoup.nodes.Element.class);

        when(mockConn.userAgent(anyString())).thenReturn(mockConn);
        when(mockConn.timeout(anyInt())).thenReturn(mockConn);
        when(mockConn.get()).thenReturn(mockDoc);
        when(mockDoc.title()).thenReturn("Page");
        when(mockDoc.selectFirst("meta[name=description]")).thenReturn(null);
        when(mockDoc.selectFirst("meta[property=og:description]")).thenReturn(ogEl);
        when(ogEl.attr("content")).thenReturn("OG description");
        when(mockDoc.body()).thenReturn(bodyEl);
        when(bodyEl.text()).thenReturn("Short body");

        try (MockedStatic<org.jsoup.Jsoup> jsoupMock = mockStatic(org.jsoup.Jsoup.class)) {
            jsoupMock.when(() -> org.jsoup.Jsoup.connect("https://example.com")).thenReturn(mockConn);

            mockMvc.perform(post("/api/trips/scrape-link").session(authenticatedSession())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"url\":\"https://example.com\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.description").value("OG description"));
        }
    }

    @Test
    void scrapeLink_shouldTruncateLongBody() throws Exception {
        org.jsoup.Connection mockConn = mock(org.jsoup.Connection.class);
        org.jsoup.nodes.Document mockDoc = mock(org.jsoup.nodes.Document.class);
        org.jsoup.nodes.Element bodyEl = mock(org.jsoup.nodes.Element.class);

        when(mockConn.userAgent(anyString())).thenReturn(mockConn);
        when(mockConn.timeout(anyInt())).thenReturn(mockConn);
        when(mockConn.get()).thenReturn(mockDoc);
        when(mockDoc.title()).thenReturn("Page");
        when(mockDoc.selectFirst("meta[name=description]")).thenReturn(null);
        when(mockDoc.selectFirst("meta[property=og:description]")).thenReturn(null);
        when(mockDoc.body()).thenReturn(bodyEl);
        when(bodyEl.text()).thenReturn("x".repeat(2000));

        try (MockedStatic<org.jsoup.Jsoup> jsoupMock = mockStatic(org.jsoup.Jsoup.class)) {
            jsoupMock.when(() -> org.jsoup.Jsoup.connect("https://example.com")).thenReturn(mockConn);

            mockMvc.perform(post("/api/trips/scrape-link").session(authenticatedSession())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"url\":\"https://example.com\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.text").value("x".repeat(1000)));
        }
    }

    @Test
    void scrapeLink_shouldHandleNullBody() throws Exception {
        org.jsoup.Connection mockConn = mock(org.jsoup.Connection.class);
        org.jsoup.nodes.Document mockDoc = mock(org.jsoup.nodes.Document.class);

        when(mockConn.userAgent(anyString())).thenReturn(mockConn);
        when(mockConn.timeout(anyInt())).thenReturn(mockConn);
        when(mockConn.get()).thenReturn(mockDoc);
        when(mockDoc.title()).thenReturn("Page");
        when(mockDoc.selectFirst("meta[name=description]")).thenReturn(null);
        when(mockDoc.selectFirst("meta[property=og:description]")).thenReturn(null);
        when(mockDoc.body()).thenReturn(null);

        try (MockedStatic<org.jsoup.Jsoup> jsoupMock = mockStatic(org.jsoup.Jsoup.class)) {
            jsoupMock.when(() -> org.jsoup.Jsoup.connect("https://example.com")).thenReturn(mockConn);

            mockMvc.perform(post("/api/trips/scrape-link").session(authenticatedSession())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"url\":\"https://example.com\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.text").value(""));
        }
    }

    @Test
    void scrapeLink_shouldHandleException() throws Exception {
        try (MockedStatic<org.jsoup.Jsoup> jsoupMock = mockStatic(org.jsoup.Jsoup.class)) {
            jsoupMock.when(() -> org.jsoup.Jsoup.connect("https://broken.com"))
                    .thenThrow(new RuntimeException("Connection failed"));

            mockMvc.perform(post("/api/trips/scrape-link").session(authenticatedSession())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"url\":\"https://broken.com\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.error").value("Could not fetch page"));
        }
    }

    // --- Calendar Export (day param) ---

    @Test
    void exportCalendar_withDayParam_shouldReturnIcs() throws Exception {
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L))
                .thenReturn(Optional.of(TripMember.builder().id(1L).role("EDITOR").build()));
        when(calendarService.generateIcs(1L, 2)).thenReturn("BEGIN:VCALENDAR\nEND:VCALENDAR");

        mockMvc.perform(get("/api/trips/1/calendar").session(authenticatedSession()).param("day", "2"))
                .andExpect(status().isOk())
                .andExpect(header().string("Content-Type", "text/calendar"));
    }

    // --- addExpense with splitAmong as comma string ---

    @Test
    void addExpense_withSplitAmongString_shouldReturn200() throws Exception {
        Expense expense = Expense.builder().id(1L).amount(new BigDecimal("60")).currency("USD").category("Food").build();
        when(expenseService.addExpense(any(), any(), any(), any(), any(), any(), any(), any(), any())).thenReturn(expense);

        mockMvc.perform(post("/api/trips/1/expenses").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"paidById\":1,\"amount\":\"60\",\"currency\":\"USD\",\"category\":\"Food\",\"splitAmong\":\"1,2,3\"}"))
                .andExpect(status().isOk());
    }

    // --- Propose with minimal fields ---

    @Test
    void proposeActivity_minimalFields_shouldReturn200() throws Exception {
        ItineraryStop stop = ItineraryStop.builder().id(1L).name("Beach").build();
        when(tripService.proposeActivity(any(), any(), anyInt(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(stop);

        mockMvc.perform(post("/api/trips/1/itinerary/propose").session(authenticatedSession())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"dayNumber\":\"1\",\"name\":\"Beach\"}"))
                .andExpect(status().isOk());
    }
}
