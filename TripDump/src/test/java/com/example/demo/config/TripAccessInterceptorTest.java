package com.example.demo.config;

import com.example.demo.model.*;
import com.example.demo.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.HandlerMapping;

import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class TripAccessInterceptorTest {
    TripMemberRepository members;
    ItineraryStopRepository stops;
    ExpenseRepository expenses;
    ExpenseShareRepository shares;
    TripAccessInterceptor access;

    @BeforeEach
    void setup() {
        members = mock(TripMemberRepository.class);
        stops = mock(ItineraryStopRepository.class);
        expenses = mock(ExpenseRepository.class);
        shares = mock(ExpenseShareRepository.class);
        access = new TripAccessInterceptor(members, stops, expenses, shares);
    }

    MockHttpServletRequest request(String method, String path, String route, Map<String, String> variables) {
        var request = new MockHttpServletRequest(method, path);
        request.getSession().setAttribute("userId", 1L);
        request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, route);
        request.setAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE, variables);
        return request;
    }

    private void member(long tripId, String role) {
        when(members.findByTripIdAndUserId(tripId, 1L)).thenReturn(Optional.of(TripMember.builder().role(role).build()));
    }

    @Test
    void calendarRequiresMembership() throws Exception {
        var response = new MockHttpServletResponse();
        assertFalse(access.preHandle(request("GET", "/api/trips/2/calendar", "/api/trips/{id}/calendar", Map.of("id", "2")), response, new Object()));
        assertEquals(403, response.getStatus());
    }

    @Test
    void encodedTripIdCannotBypassMembershipCheck() throws Exception {
        var response = new MockHttpServletResponse();
        assertFalse(access.preHandle(request("GET", "/api/trips/%32/calendar", "/api/trips/{id}/calendar", Map.of("id", "2")), response, new Object()));
        assertEquals(403, response.getStatus());
        verify(members).findByTripIdAndUserId(2L, 1L);
    }

    @Test
    void matrixParameterCannotBypassOwnerCheck() throws Exception {
        member(2L, "EDITOR");
        var response = new MockHttpServletResponse();
        assertFalse(access.preHandle(request("DELETE", "/api/trips/2;ignored=value", "/api/trips/{id}", Map.of("id", "2")), response, new Object()));
        assertEquals(403, response.getStatus());
    }

    @Test
    void encodedStandaloneActivityUpdateChecksMembershipAndViewerRole() throws Exception {
        when(stops.findById(5L)).thenReturn(Optional.of(ItineraryStop.builder().trip(Trip.builder().id(2L).build()).build()));
        member(2L, "VIEWER");
        var response = new MockHttpServletResponse();
        assertFalse(access.preHandle(request("PUT", "/api/trips/itinerary/%35", "/api/trips/itinerary/{stopId}", Map.of("stopId", "5")), response, new Object()));
        assertEquals(403, response.getStatus());
    }

    @Test
    void replacementCannotUseActivityFromAnotherTrip() throws Exception {
        when(stops.findById(5L)).thenReturn(Optional.of(ItineraryStop.builder().trip(Trip.builder().id(3L).build()).build()));
        var response = new MockHttpServletResponse();
        assertFalse(access.preHandle(request("POST", "/api/trips/2/itinerary/5/replace", "/api/trips/{id}/itinerary/{stopId}/replace",
                Map.of("id", "2", "stopId", "5")), response, new Object()));
        assertEquals(404, response.getStatus());
        verifyNoInteractions(members);
    }

    @Test
    void standaloneExpenseDeletionRequiresOwningTripMembership() throws Exception {
        when(expenses.findById(9L)).thenReturn(Optional.of(Expense.builder().trip(Trip.builder().id(3L).build()).build()));
        var response = new MockHttpServletResponse();
        assertFalse(access.preHandle(request("DELETE", "/api/trips/expenses/9", "/api/trips/expenses/{expenseId}", Map.of("expenseId", "9")), response, new Object()));
        assertEquals(403, response.getStatus());
        verify(members).findByTripIdAndUserId(3L, 1L);
    }

    @Test
    void expenseShareSettlementRequiresOwningTripMembership() throws Exception {
        when(shares.findById(8L)).thenReturn(Optional.of(ExpenseShare.builder().expense(
                Expense.builder().trip(Trip.builder().id(3L).build()).build()).build()));
        var response = new MockHttpServletResponse();
        assertFalse(access.preHandle(request("POST", "/api/trips/expenses/shares/8/settle", "/api/trips/expenses/shares/{shareId}/settle", Map.of("shareId", "8")), response, new Object()));
        assertEquals(403, response.getStatus());
        verify(members).findByTripIdAndUserId(3L, 1L);
    }

    @Test
    void expenseWritesRejectViewOnlyMembership() throws Exception {
        when(expenses.findById(9L)).thenReturn(Optional.of(Expense.builder().trip(Trip.builder().id(3L).build()).build()));
        member(3L, "VIEWER");
        var response = new MockHttpServletResponse();
        assertFalse(access.preHandle(request("DELETE", "/api/trips/expenses/9", "/api/trips/expenses/{expenseId}", Map.of("expenseId", "9")), response, new Object()));
        assertEquals(403, response.getStatus());
    }

    @Test
    void expenseEditorCanDeleteTheirTripsExpense() throws Exception {
        when(expenses.findById(9L)).thenReturn(Optional.of(Expense.builder().trip(Trip.builder().id(3L).build()).build()));
        member(3L, "EDITOR");
        assertTrue(access.preHandle(request("DELETE", "/api/trips/expenses/9", "/api/trips/expenses/{expenseId}", Map.of("expenseId", "9")),
                new MockHttpServletResponse(), new Object()));
    }

    @Test
    void invalidMappedIdentifierIsRejectedInsteadOfSkippingAuthorization() throws Exception {
        var response = new MockHttpServletResponse();
        assertFalse(access.preHandle(request("GET", "/api/trips/999999999999999999999", "/api/trips/{id}", Map.of("id", "999999999999999999999")), response, new Object()));
        assertEquals(400, response.getStatus());
    }

    @Test
    void crossOriginMutationRejected() throws Exception {
        var request = request("POST", "/api/auth/code/request", "/api/auth/code/request", Map.of());
        request.addHeader("Origin", "https://untrusted.example");
        var response = new MockHttpServletResponse();
        assertFalse(access.preHandle(request, response, new Object()));
        assertEquals(403, response.getStatus());
    }

    @Test
    void memberCanExportOwnCalendar() throws Exception {
        member(2L, "VIEWER");
        assertTrue(access.preHandle(request("GET", "/api/trips/2/calendar", "/api/trips/{id}/calendar", Map.of("id", "2")), new MockHttpServletResponse(), new Object()));
    }

    @Test
    void unauthenticatedRequestsCannotReachProtectedRoutes() throws Exception {
        var request = request("GET", "/api/trips", "/api/trips", Map.of());
        request.getSession().invalidate();
        var response = new MockHttpServletResponse();
        assertFalse(access.preHandle(request, response, new Object()));
        assertEquals(401, response.getStatus());
    }
}
