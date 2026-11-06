package com.example.demo.controller;

import com.example.demo.dto.*;
import com.example.demo.model.*;
import com.example.demo.repository.*;
import com.example.demo.service.*;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;

import java.math.BigDecimal;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Direct controller unit tests: request validation, responses, permissions and delegation. */
@ExtendWith(MockitoExtension.class)
class TripControllerExtendedTest {
    @Mock TripService tripService;
    @Mock DayQuickActionService dayQuickActions;
    @Mock VoteService voteService;
    @Mock ExpenseService expenseService;
    @Mock MembershipService membershipService;
    @Mock CalendarService calendarService;
    @Mock GeminiService geminiService;
    @Mock NotificationService notificationService;
    @Mock ChatMessageRepository chatMessageRepository;
    @Mock UserRepository userRepository;
    @Mock InvitationRepository invitationRepository;
    @Mock TripMemberRepository tripMemberRepository;
    @InjectMocks TripController controller;

    private static HttpSession authenticated() {
        HttpSession session = mock(HttpSession.class);
        when(session.getAttribute("userId")).thenReturn(42L);
        return session;
    }
    private static void status(int expected, ResponseEntity<?> response) {
        assertEquals(expected, response.getStatusCode().value(), String.valueOf(response.getBody()));
    }
    private static Trip trip() { return Trip.builder().id(5L).city("Sydney").country("Australia").groupSize(3).build(); }
    private static User user() { return User.builder().id(42L).email("member@example.com").name("Member").build(); }

    @Test void unauthenticatedTripCrudIsRejected() {
        HttpSession session = mock(HttpSession.class);
        status(401, controller.listTrips(session));
        status(401, controller.createTrip(new CreateTripRequest(), session));
        status(401, controller.getTripDetail(5L, session));
        status(401, controller.editTrip(5L, Map.of("city", "Sydney"), session));
        status(401, controller.deleteTrip(5L, session));
        verifyNoInteractions(tripService);
    }

    @Test void tripCrudDelegatesWhenAuthenticated() {
        HttpSession session = authenticated();
        when(tripService.getTripsForUser(42L)).thenReturn(List.of(trip()));
        when(tripService.createTrip(any(), eq(42L))).thenReturn(trip());
        when(tripService.getTripDetail(5L, 42L)).thenReturn(TripDetailResponse.builder().trip(trip()).itinerary(List.of()).build());
        status(200, controller.listTrips(session));
        status(200, controller.createTrip(new CreateTripRequest(), session));
        status(200, controller.getTripDetail(5L, session));
        status(200, controller.editTrip(5L, Map.of("city", "Sydney", "title", "Holiday"), session));
        status(200, controller.deleteTrip(5L, session));
        verify(tripService).getTripsForUser(42L);
        verify(tripService).deleteTrip(5L, 42L);
        verify(voteService).populateVoteData(anyList(), eq(42L));
    }

    @Test void tripValidationExceptionsMapToExpectedHttpStatuses() {
        HttpSession session = authenticated();
        when(tripService.createTrip(any(), eq(42L))).thenThrow(new IllegalArgumentException("bad dates"));
        when(tripService.getTripDetail(5L, 42L)).thenThrow(new IllegalArgumentException("missing"));
        doThrow(new IllegalStateException("forbidden")).when(tripService).deleteTrip(5L, 42L);
        status(400, controller.createTrip(new CreateTripRequest(), session));
        status(404, controller.getTripDetail(5L, session));
        status(401, controller.deleteTrip(5L, session));
    }

    @Test void viewerCannotAddInspirations() {
        HttpSession session = authenticated();
        when(tripMemberRepository.findByTripIdAndUserId(5L, 42L))
                .thenReturn(Optional.of(TripMember.builder().role("VIEWER").build()));
        status(401, controller.addInspiration(5L, new AddInspirationRequest(), session));
        status(401, controller.smartAddInspiration(5L, new AddInspirationRequest(), session));
        status(401, controller.processAllInspirations(5L, session));
        verifyNoInteractions(tripService);
    }

    @Test void inspirationsAndItineraryHappyPaths() {
        HttpSession session = authenticated();
        AddInspirationRequest inspiration = new AddInspirationRequest();
        inspiration.setType("TEXT"); inspiration.setContent("Museum");
        status(200, controller.addInspiration(5L, inspiration, session));
        status(200, controller.smartAddInspiration(5L, inspiration, session));
        status(200, controller.deleteInspiration(5L, 9L, session));
        status(200, controller.getInspirationHistory(5L, session));
        status(200, controller.processAllInspirations(5L, session));
        status(200, controller.getItinerary(5L, 2, session));
        status(200, controller.addStopsBatch(5L, List.of(Map.of("name", "Museum")), session));
        status(200, controller.suggestReplacement(5L, Map.of("name", "Museum"), session));
        status(200, controller.generateItinerary(5L));
        status(200, controller.fillDay(5L, Map.of("dayNumber", "2"), session));
        status(200, controller.replaceItineraryItem(5L, 10L, Map.of("hint", "Indoors"), session));
        verify(tripService).getItinerary(5L, 2);
        verify(tripService).fillDay(5L, 2, null);
        verify(tripService).replaceItineraryItem(5L, 10L, "Indoors", null);
    }

    @Test void aiFailuresReturnServiceUnavailable() {
        HttpSession session = authenticated();
        when(tripService.generateItinerary(5L)).thenThrow(new AiServiceException("Provider unavailable"));
        when(tripService.processAllInspirations(5L)).thenThrow(new AiServiceException("Unavailable"));
        status(503, controller.generateItinerary(5L));
        status(503, controller.processAllInspirations(5L, session));
    }

    @Test void quickActionRejectsMalformedAndExpiredRequests() {
        HttpSession session = authenticated();
        status(400, controller.previewDayQuickAction(5L, Map.of("dayNumber", "invalid"), session));
        status(400, controller.applyDayQuickAction(5L, Map.of("previewId", "p"), session));
        status(400, controller.applyDayQuickAction(5L, Map.of("previewId", "p", "selectedStopIds", List.of(1.5)), session));
        status(400, controller.applyDayQuickAction(5L, Map.of("previewId", "p", "selectedStopIds", List.of(2L)), session));
    }

    @Test void itineraryEditingAndVoting() {
        HttpSession session = authenticated();
        status(200, controller.proposeActivity(5L, Map.of("dayNumber", "2", "name", "Art gallery", "duration", "60", "estimatedCostPerPerson", "25.50", "latitude", "-33.8", "longitude", "151.2"), session));
        verify(tripService).proposeActivity(eq(5L), eq(42L), eq(2), isNull(), eq("Art gallery"), isNull(), isNull(), eq(60), eq(25.50), eq(-33.8), eq(151.2));
        UpdateStopRequest updated = new UpdateStopRequest();
        updated.setName("New name"); updated.setClearEstimatedCostPerPerson(true);
        status(200, controller.updateStop(10L, updated));
        verify(tripService).updateStop(eq(10L), isNull(), eq("New name"), isNull(), isNull(), isNull(), isNull(), isNull(), eq(true));
        status(200, controller.setItemStatus(10L, Map.of("status", "CONFIRMED"), session));
        status(200, controller.moveStop(5L, 10L, Map.of("direction", "UP"), session));
        status(200, controller.deleteStop(10L));
        when(voteService.toggleVote(10L, 42L)).thenReturn(true);
        when(voteService.getVoteCount(10L)).thenReturn(3);
        var voted = controller.toggleVote(10L, session);
        status(200, voted);
        assertEquals(3, ((Map<?, ?>) voted.getBody()).get("count"));
    }

    @Test void membershipMutationsCallServiceWithActingUser() {
        HttpSession session = authenticated();
        status(200, controller.changeRole(5L, 9L, Map.of("role", "EDITOR"), session));
        status(200, controller.removeMember(5L, 9L, session));
        status(200, controller.transferOwnership(5L, Map.of("newOwnerId", 9L), session));
        status(200, controller.leaveTrip(5L, session));
        status(200, controller.revokeInvitation(11L, session));
        verify(membershipService).changeRole(5L, 9L, "EDITOR", 42L);
        verify(membershipService).removeMember(5L, 9L, 42L);
        verify(membershipService).transferOwnership(5L, 9L, 42L);
        verify(membershipService).leaveTrip(5L, 42L);
        verify(membershipService).revokeInvitation(11L, 42L);
    }

    @Test void invitationsAreRestrictedToCorrectEmail() {
        HttpSession session = authenticated();
        when(userRepository.findById(42L)).thenReturn(Optional.of(user()));
        Invitation wrong = Invitation.builder().id(11L).email("other@example.com").trip(trip()).build();
        when(invitationRepository.findById(11L)).thenReturn(Optional.of(wrong));
        status(403, controller.acceptInvitation(11L, session));
        status(403, controller.declineInvitation(11L, session));
        verify(invitationRepository, never()).save(any());
    }

    @Test void inviteAcceptanceCreatesMembershipAndDeclineUpdatesStatus() {
        HttpSession session = authenticated();
        when(userRepository.findById(42L)).thenReturn(Optional.of(user()));
        Invitation accepted = Invitation.builder().id(11L).email("member@example.com").trip(trip()).build();
        Invitation declined = Invitation.builder().id(12L).email("member@example.com").trip(trip()).build();
        when(invitationRepository.findById(11L)).thenReturn(Optional.of(accepted));
        when(invitationRepository.findById(12L)).thenReturn(Optional.of(declined));
        status(200, controller.acceptInvitation(11L, session));
        status(200, controller.declineInvitation(12L, session));
        assertEquals("ACCEPTED", accepted.getStatus());
        assertEquals("DECLINED", declined.getStatus());
        verify(tripMemberRepository).save(argThat(m -> "EDITOR".equals(m.getRole()) && m.getUser().getId().equals(42L)));
    }

    @Test void pendingInvitationsExcludeNonPending() {
        HttpSession session = authenticated();
        when(userRepository.findById(42L)).thenReturn(Optional.of(user()));
        Invitation pending = Invitation.builder().id(11L).email("member@example.com").trip(trip()).status("PENDING").build();
        Invitation accepted = Invitation.builder().id(12L).email("member@example.com").trip(trip()).status("ACCEPTED").build();
        when(invitationRepository.findByEmail("member@example.com")).thenReturn(List.of(pending, accepted));
        var response = controller.getPendingInvitations(session);
        status(200, response);
        assertEquals(1, ((List<?>) response.getBody()).size());
    }

    @Test void expensesValidateCustomSharesAndParseSplitAmounts() {
        HttpSession session = authenticated();
        status(400, controller.addExpense(5L, Map.of("customShares", "bad"), session));
        status(400, controller.addExpense(5L, Map.of("customShares", List.of(Map.of("userId", 9))), session));
        status(200, controller.addExpense(5L, Map.of("paidById", "42", "amount", "30.00", "currency", "AUD", "category", "FOOD", "description", "Dinner", "splitAmong", "42, 9"), session));
        verify(expenseService).addExpense(eq(5L), eq(42L), eq(new BigDecimal("30.00")), eq("AUD"), eq("FOOD"), eq("Dinner"), eq(List.of(42L, 9L)), isNull());
        status(200, controller.getExpenses(5L));
        status(200, controller.deleteExpense(22L, session));
        status(200, controller.toggleOwed(5L));
    }

    @Test void aiSettingsAndUnavailableTips() {
        HttpSession session = authenticated();
        when(geminiService.getProvider()).thenReturn("openai");
        when(geminiService.getModel()).thenReturn("gpt-6-sol");
        status(200, controller.aiStatus());
        status(200, controller.setAiProvider(Map.of("provider", "openai"), session));
        verify(geminiService).setProvider("openai");
        when(tripService.getTripDetail(5L, 42L)).thenReturn(TripDetailResponse.builder().trip(trip()).build());
        status(503, controller.getTravelTips(5L, session));
        when(geminiService.generateTravelTips("Sydney", "Australia")).thenReturn("Carry sunscreen");
        status(200, controller.getTravelTips(5L, session));
        var weather = controller.getWeather(5L, session);
        status(200, weather);
        assertEquals(false, ((Map<?, ?>) weather.getBody()).get("available"));
    }

    @Test void messagesAreValidatedAndPersisted() {
        HttpSession session = authenticated();
        status(400, controller.sendChatMessage(5L, Map.of("content", " "), session));
        when(userRepository.findById(42L)).thenReturn(Optional.of(user()));
        when(tripService.getTripDetail(5L, 42L)).thenReturn(TripDetailResponse.builder().trip(trip()).build());
        when(chatMessageRepository.save(any(ChatMessage.class))).thenAnswer(call -> call.getArgument(0));
        status(200, controller.sendChatMessage(5L, Map.of("content", "Hello team"), session));
        status(200, controller.getChatMessages(5L, session));
        verify(chatMessageRepository).save(argThat(m -> "Hello team".equals(m.getContent()) && m.getSenderId().equals(42L)));
    }

    @Test void calendarDownloadAndInvalidScrape() {
        when(calendarService.generateIcs(5L, null)).thenReturn("BEGIN:VCALENDAR\r\nEND:VCALENDAR");
        var response = controller.exportCalendar(5L, null);
        status(200, response);
        assertArrayEquals("BEGIN:VCALENDAR\r\nEND:VCALENDAR".getBytes(java.nio.charset.StandardCharsets.UTF_8), (byte[]) response.getBody());
        assertTrue(response.getHeaders().getFirst("Content-Disposition").contains("trip-5.ics"));
        status(400, controller.scrapeLink(Map.of("url", " ")));
    }

    @Test void inspirationHistoryCannotBeClearedByViewer() {
        HttpSession session = authenticated();
        status(403, controller.clearInspirationHistory(Map.of("tripId", "5"), session));
        when(tripMemberRepository.findByTripIdAndUserId(5L, 42L))
                .thenReturn(Optional.of(TripMember.builder().role("VIEWER").build()));
        status(403, controller.clearInspirationHistory(Map.of("tripId", "5"), session));
        verify(tripService, never()).clearInspirationHistory(anyLong());
    }

    @Test void editorCanClearInspirationHistory() {
        HttpSession session = authenticated();
        when(tripMemberRepository.findByTripIdAndUserId(5L, 42L))
                .thenReturn(Optional.of(TripMember.builder().role("EDITOR").build()));
        status(200, controller.clearInspirationHistory(Map.of("tripId", "5"), session));
        verify(tripService).clearInspirationHistory(5L);
    }
}
