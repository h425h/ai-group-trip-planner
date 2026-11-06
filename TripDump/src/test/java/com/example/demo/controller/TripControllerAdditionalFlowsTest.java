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
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** HTTP adaptation tests for validation, parsed requests, and role-aware responses. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TripControllerAdditionalFlowsTest {
    @Mock TripService service;
    @Mock DayQuickActionService quick;
    @Mock VoteService votes;
    @Mock ExpenseService expenses;
    @Mock MembershipService memberships;
    @Mock CalendarService calendar;
    @Mock GeminiService ai;
    @Mock NotificationService notifications;
    @Mock ChatMessageRepository chat;
    @Mock UserRepository users;
    @Mock InvitationRepository invites;
    @Mock TripMemberRepository tripMembers;
    @InjectMocks TripController controller;

    private HttpSession auth() {
        HttpSession session = mock(HttpSession.class);
        when(session.getAttribute("userId")).thenReturn(42L);
        return session;
    }
    private static Trip trip() { return Trip.builder().id(5L).city("Sydney").groupSize(1).build(); }
    private static int status(org.springframework.http.ResponseEntity<?> r) { return r.getStatusCode().value(); }

    @Test void editParsesMultiCityRequestAndRejectsBadDayNumber() {
        HttpSession session = auth();
        when(service.editTrip(eq(5L), any(), any(), any(), any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(trip());
        Map<String,Object> body = new HashMap<>();
        body.put("city", "Sydney"); body.put("country", "Australia");
        body.put("legs", List.of(Map.of("city", "Sydney", "startDay", "1", "endDay", "2")));
        assertEquals(200, status(controller.editTrip(5L, body, session)));
        verify(service).editTrip(eq(5L), eq("Sydney"), isNull(), isNull(), isNull(), isNull(),
                isNull(), isNull(), isNull(), eq("Australia"), argThat(legs -> legs.size() == 1
                        && "Sydney".equals(legs.getFirst().getCity()) && legs.getFirst().getEndDay() == 2));
        assertEquals(400, status(controller.editTrip(5L, Map.of("legs", List.of(Map.of("city", "Sydney", "startDay", "invalid"))), session)));
    }

    @Test void invitationStillWorksWhenTripExceedsOriginalGroupSize() {
        HttpSession session = auth();
        when(service.getTripDetail(5L, 42L)).thenReturn(TripDetailResponse.builder()
                .trip(trip()).members(List.of(TripDetailResponse.MemberInfo.builder().userId(42L).build()))
                .invitations(List.of()).build());
        when(service.inviteFriend(5L, 42L, "friend@example.com", "VIEWER"))
                .thenReturn(Invitation.builder().id(11L).email("friend@example.com").status("PENDING").build());
        var response = controller.invite(5L, Map.of("email", "FRIEND@EXAMPLE.COM", "role", "VIEWER"), session);
        assertEquals(200, status(response));
        assertTrue(((Map<?, ?>) response.getBody()).containsKey("warning"));
    }

    @Test void invitationFailsCleanlyWhenRoleOrEmailIsInvalid() {
        HttpSession session = auth();
        assertEquals(400, status(controller.invite(5L, Map.of("email", "not-an-email"), session)));
        when(service.getTripDetail(5L, 42L)).thenThrow(new IllegalStateException("not a member"));
        assertEquals(403, status(controller.invite(5L, Map.of("email", "valid@example.com"), session)));
    }

    @Test void customExpenseSharesAreParsedWithoutLosingCents() {
        HttpSession session = auth();
        Map<String,Object> body = new HashMap<>();
        body.put("paidById", "42"); body.put("amount", "19.99");
        body.put("category", "FOOD"); body.put("currency", "AUD"); body.put("description", "Dinner");
        body.put("customShares", List.of(Map.of("userId", "42", "amount", "9.99"), Map.of("userId", "43", "amount", "10.00")));
        assertEquals(200, status(controller.addExpense(5L, body, session)));
        verify(expenses).addExpense(eq(5L), eq(42L), eq(new BigDecimal("19.99")), eq("AUD"), eq("FOOD"),
                eq("Dinner"), isNull(), argThat(shares -> shares.size() == 2
                        && shares.getFirst().amount().compareTo(new BigDecimal("9.99")) == 0));
        assertEquals(400, status(controller.addExpense(5L, Map.of("paidById", "42", "amount", "bad"), session)));
    }

    @Test void legacySettleEndpointRejectsFalseRepaymentConfirmation() {
        assertEquals(410, status(controller.settleShare(10L, auth())));
        assertEquals(401, status(controller.settleShare(10L, mock(HttpSession.class))));
        verifyNoInteractions(expenses);
    }

    @Test void rejectedProviderChangesAndUnauthenticatedChatAreVisible() {
        HttpSession session = auth();
        doThrow(new IllegalArgumentException("invalid provider")).when(ai).setProvider("bad");
        assertEquals(400, status(controller.setAiProvider(Map.of("provider", "bad"), session)));
        assertEquals(400, status(controller.setAiProvider(Map.of("provider", "openai"), mock(HttpSession.class))));
        assertEquals(401, status(controller.getChatMessages(5L, mock(HttpSession.class))));
    }

    @Test void invalidLinkDoesNotCrashTheApplication() {
        assertEquals(200, status(controller.scrapeLink(Map.of("url", "not-a-url"))));
    }
}
