package com.example.demo.controller;

import com.example.demo.dto.TripDetailResponse;
import com.example.demo.model.*;
import com.example.demo.repository.*;
import com.example.demo.service.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.mock.web.MockHttpSession;

import java.time.Instant;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** Additional route and permission behaviours from unexercised production branches. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class TripControllerFinalEdgesTest {
    @Mock TripService trips;
    @Mock DayQuickActionService quick;
    @Mock VoteService votes;
    @Mock ExpenseService expenses;
    @Mock MembershipService memberships;
    @Mock CalendarService calendar;
    @Mock GeminiService ai;
    @Mock NotificationService notices;
    @Mock ChatMessageRepository chat;
    @Mock UserRepository users;
    @Mock InvitationRepository invitations;
    @Mock TripMemberRepository members;
    @InjectMocks TripController controller;

    private MockHttpSession session() {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userId", 42L);
        return session;
    }
    private static Trip trip() { return Trip.builder().id(5L).city("Sydney").groupSize(5).build(); }
    private static User sender() { return User.builder().id(42L).name("Alex").email("alex@example.com")
            .profilePicture("/img/alex.png").avatarColor("#aabbcc").build(); }
    private static User recipient() { return User.builder().id(9L).name("Sam").email("sam@example.com")
            .profilePicture("/img/sam.png").avatarColor("#112233").build(); }

    @Test void mentionNotificationIsSentOnlyOnceForRepeatedMentions() {
        when(users.findById(42L)).thenReturn(Optional.of(sender()));
        when(trips.getTripDetail(5L, 42L)).thenReturn(TripDetailResponse.builder().trip(trip()).build());
        when(chat.save(any(ChatMessage.class))).thenAnswer(inv -> inv.getArgument(0));
        when(members.findByTripId(5L)).thenReturn(List.of(
                TripMember.builder().user(sender()).build(),
                TripMember.builder().user(recipient()).build()));
        var response = controller.sendChatMessage(5L, Map.of("content", "Hi @Sam, and thank you @Sam!"), session());
        assertEquals(200, response.getStatusCode().value());
        verify(notices, times(1)).notifyUser(argThat(u -> u.getId().equals(9L)), any(Trip.class), eq("CHAT_MENTION"), contains("mentioned you"));
        ChatMessage message = (ChatMessage) response.getBody();
        assertEquals("/img/alex.png", message.getSenderProfilePicture());
        assertEquals("#aabbcc", message.getSenderAvatarColor());
    }

    @Test void chatProfileLookupsAreCachedForRepeatedAuthors() {
        ChatMessage first = ChatMessage.builder().id(1L).senderId(9L).content("Hello").build();
        ChatMessage second = ChatMessage.builder().id(2L).senderId(9L).content("Again").build();
        when(chat.findByTripIdOrderByCreatedAtAsc(5L)).thenReturn(List.of(first, second));
        when(users.findById(9L)).thenReturn(Optional.of(recipient()));
        var response = controller.getChatMessages(5L, session());
        assertEquals(200, response.getStatusCode().value());
        assertEquals("/img/sam.png", first.getSenderProfilePicture());
        assertEquals("#112233", second.getSenderAvatarColor());
        verify(users, times(1)).findById(9L);
    }

    @Test void acceptedInvitationDoesNotCreateDuplicateMembership() {
        when(users.findById(42L)).thenReturn(Optional.of(User.builder().id(42L).name("Alex").email("sam@example.com").build()));
        Invitation invitation = Invitation.builder().id(10L).email("sam@example.com").trip(trip())
                .role("VIEWER").build();
        when(invitations.findById(10L)).thenReturn(Optional.of(invitation));
        when(members.existsByTripIdAndUserId(5L, 42L)).thenReturn(true);
        assertEquals(200, controller.acceptInvitation(10L, session()).getStatusCode().value());
        verify(members, never()).save(any(TripMember.class));
        verify(invitations).save(invitation);
        assertEquals("ACCEPTED", invitation.getStatus());
    }

    @Test void pendingInvitationsIncludeInviterAndIgnoreCompletedOnes() {
        Invitation pending = Invitation.builder().id(10L).email("alex@example.com").trip(trip())
                .invitedBy(recipient()).status("PENDING").build();
        Invitation old = Invitation.builder().id(11L).email("alex@example.com").trip(trip())
                .status("DECLINED").build();
        when(users.findById(42L)).thenReturn(Optional.of(sender()));
        when(invitations.findByEmail("alex@example.com")).thenReturn(List.of(pending, old));
        var response = controller.getPendingInvitations(session());
        assertEquals(200, response.getStatusCode().value());
        List<?> body = (List<?>) response.getBody();
        assertEquals(1, body.size());
        assertEquals("Sam", ((Map<?, ?>) body.getFirst()).get("invitedBy"));
    }

    @Test void quickActionPreviewIsStoredAndCannotBeReused() {
        var preview = new DayQuickActionService.Preview("preview-1", 5L, 2, 42L,
                "walking", Instant.now(), List.of());
        when(quick.preview(5L, 2, 42L, "walking")).thenReturn(preview);
        when(quick.apply(eq(preview), eq(5L), eq(42L), eq("preview-1"), eq(List.<Long>of())))
                .thenReturn(List.of());
        var session = session();
        var request = Map.<String, Object>of("dayNumber", 2, "action", "walking");
        assertEquals(200, controller.previewDayQuickAction(5L, request, session).getStatusCode().value());
        assertSame(preview, session.getAttribute("dayQuickActionPreview"));
        var apply = Map.<String, Object>of("previewId", "preview-1", "selectedStopIds", List.of());
        assertEquals(200, controller.applyDayQuickAction(5L, apply, session).getStatusCode().value());
        assertNull(session.getAttribute("dayQuickActionPreview"));
        assertEquals(400, controller.applyDayQuickAction(5L, apply, session).getStatusCode().value());
        verify(quick, times(1)).apply(eq(preview), eq(5L), eq(42L), eq("preview-1"), eq(List.<Long>of()));
    }

    @Test void quickActionServiceErrorsMapToExpectedHttpStatus() {
        doThrow(new IllegalStateException("Plan changed"))
                .when(quick).apply(any(), eq(5L), eq(42L), eq("preview-2"), anyList());
        var preview = new DayQuickActionService.Preview("preview-2", 5L, 1, 42L,
                "walking", Instant.now(), List.of());
        var session = session();
        session.setAttribute("dayQuickActionPreview", preview);
        assertEquals(409, controller.applyDayQuickAction(5L,
                Map.of("previewId", "preview-2", "selectedStopIds", List.of(1L)), session).getStatusCode().value());
        when(quick.preview(eq(5L), eq(1), eq(42L), eq("walking")))
                .thenThrow(new AiServiceException("AI unavailable"))
                .thenThrow(new IllegalStateException("No editor access"));
        assertEquals(503, controller.previewDayQuickAction(5L,
                Map.of("dayNumber", 1, "action", "walking"), session()).getStatusCode().value());
        assertEquals(403, controller.previewDayQuickAction(5L,
                Map.of("dayNumber", 1, "action", "walking"), session()).getStatusCode().value());
    }

    @Test void travelTipsDoNotHideRealProviderErrors() {
        when(trips.getTripDetail(5L, 42L)).thenReturn(TripDetailResponse.builder().trip(trip()).build());
        when(ai.generateTravelTips("Sydney", null)).thenThrow(new AiServiceException("Quota exceeded"));
        var response = controller.getTravelTips(5L, session());
        assertEquals(503, response.getStatusCode().value());
        assertEquals("Quota exceeded", ((Map<?, ?>)response.getBody()).get("error"));
    }
}
