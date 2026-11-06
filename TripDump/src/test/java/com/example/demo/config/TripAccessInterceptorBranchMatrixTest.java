package com.example.demo.config;

import com.example.demo.model.*;
import com.example.demo.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.HandlerMapping;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/** Route and method authorization matrix, including alternate URI variable names and origins. */
class TripAccessInterceptorBranchMatrixTest {
    TripMemberRepository members = mock(TripMemberRepository.class);
    ItineraryStopRepository stops = mock(ItineraryStopRepository.class);
    ExpenseRepository expenses = mock(ExpenseRepository.class);
    ExpenseShareRepository shares = mock(ExpenseShareRepository.class);
    TripAccessInterceptor filter = new TripAccessInterceptor(members, stops, expenses, shares);

    MockHttpServletRequest request(String method, String route, Map<String,String> vars) {
        var req = new MockHttpServletRequest(method, "/test");
        req.getSession().setAttribute("userId", 3L);
        req.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, route);
        req.setAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE, vars);
        return req;
    }
    int status(MockHttpServletRequest r) throws Exception {
        var response = new MockHttpServletResponse();
        boolean permitted = filter.preHandle(r, response, new Object());
        return permitted ? 200 : response.getStatus();
    }
    void role(long trip, String role) {
        when(members.findByTripIdAndUserId(trip, 3L)).thenReturn(Optional.of(TripMember.builder().role(role).build()));
    }

    @Test void originSchemeHostAndPortAreStrictlyCheckedOnMutations() throws Exception {
        MockHttpServletRequest accepted = request("POST", "/api/auth/code/request", Map.of());
        accepted.addHeader("Origin", "http://localhost:80");
        assertEquals(200, status(accepted));
        MockHttpServletRequest defaultPort = request("POST", "/api/auth/code/request", Map.of());
        defaultPort.addHeader("Origin", "http://localhost");
        assertEquals(200, status(defaultPort));
        for (String bad : List.of("http://different.test", "https://localhost", "http://localhost:8080", "not a uri", ":bad")) {
            MockHttpServletRequest r = request("POST", "/api/auth/code/request", Map.of());
            r.addHeader("Origin", bad);
            assertEquals(403, status(r));
        }
        MockHttpServletRequest read = request("GET", "/api/auth/code/request", Map.of());
        read.addHeader("Origin", "http://different.test");
        assertEquals(200, status(read));
        MockHttpServletRequest tls = request("DELETE", "/api/auth/logout", Map.of());
        tls.setScheme("https"); tls.setServerPort(443); tls.addHeader("Origin", "https://localhost");
        assertEquals(200, status(tls));
    }

    @Test void absentMappingAndMissingSessionCannotBypassTripAuthorization() throws Exception {
        MockHttpServletRequest noRoute = request("GET", "/api/trips", Map.of());
        noRoute.removeAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        assertEquals(404, status(noRoute));
        MockHttpServletRequest missingSession = request("GET", "/api/trips", Map.of());
        missingSession.getSession().invalidate();
        assertEquals(401, status(missingSession));
        MockHttpServletRequest malformedSession = request("GET", "/api/trips", Map.of());
        malformedSession.getSession().setAttribute("userId", "3");
        assertEquals(401, status(malformedSession));
        assertEquals(200, status(request("GET", "/api/account/profile", Map.of())));
        assertEquals(200, status(request("GET", "/api/trips", Map.of())));
        assertEquals(200, status(request("POST", "/api/auth/logout", Map.of())));
    }

    @Test void malformedIdsAndDifferentPathAndResourceTripAreRejected() throws Exception {
        for (String id : List.of("0", "-2", "bad", "9223372036854775809")) {
            assertEquals(400, status(request("GET", "/api/trips/{id}", Map.of("id", id))));
        }
        assertEquals(400, status(request("GET", "/api/trips/{id}", Map.of())));
        MockHttpServletRequest incorrectVariables = request("GET", "/api/trips/{id}", Map.of());
        incorrectVariables.setAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE, "not a map");
        assertEquals(400, status(incorrectVariables));
        when(stops.findById(11L)).thenReturn(Optional.of(ItineraryStop.builder().trip(Trip.builder().id(5L).build()).build()));
        assertEquals(404, status(request("PUT", "/api/trips/{id}/itinerary/{itemId}", Map.of("id","9","itemId","11"))));
        assertEquals(404, status(request("PUT", "/api/trips/itinerary/{stopId}", Map.of("stopId","99"))));
        assertEquals(400, status(request("PUT", "/api/trips/itinerary/{stopId}", Map.of("stopId","0"))));
    }

    @Test void ownerEditorAndViewerHaveDifferentWritePermissions() throws Exception {
        role(5L, "VIEWER");
        for (String route : List.of("/api/trips/{id}", "/api/trips/{id}/itinerary", "/api/trips/{id}/stops",
                "/api/trips/{id}/expenses", "/api/trips/{id}/starter-pack", "/api/trips/{id}/inspirations",
                "/api/trips/{id}/toggle-owed")) {
            assertEquals(403, status(request("POST", route, Map.of("id", "5"))));
        }
        assertEquals(200, status(request("GET", "/api/trips/{id}/expenses", Map.of("id", "5"))));
        assertEquals(200, status(request("HEAD", "/api/trips/{id}/expenses", Map.of("id", "5"))));
        assertEquals(200, status(request("OPTIONS", "/api/trips/{id}/expenses", Map.of("id", "5"))));
        role(5L, "EDITOR");
        assertEquals(403, status(request("DELETE", "/api/trips/{id}", Map.of("id", "5"))));
        assertEquals(200, status(request("POST", "/api/trips/{id}/expenses", Map.of("id", "5"))));
        role(5L, "OWNER");
        assertEquals(200, status(request("DELETE", "/api/trips/{id}", Map.of("id", "5"))));
    }

    @Test void resourceIdentifiersAreCheckedForActivityExpenseAndShare() throws Exception {
        when(stops.findById(11L)).thenReturn(Optional.of(ItineraryStop.builder().trip(Trip.builder().id(5L).build()).build()));
        when(expenses.findById(12L)).thenReturn(Optional.of(Expense.builder().trip(Trip.builder().id(5L).build()).build()));
        when(shares.findById(13L)).thenReturn(Optional.of(ExpenseShare.builder().expense(
                Expense.builder().trip(Trip.builder().id(5L).build()).build()).build()));
        role(5L, "EDITOR");
        assertEquals(200, status(request("PUT", "/api/trips/{id}/itinerary/{stopId}", Map.of("id","5","stopId","11"))));
        assertEquals(200, status(request("DELETE", "/api/trips/expenses/{expenseId}", Map.of("expenseId","12"))));
        assertEquals(200, status(request("POST", "/api/trips/expenses/shares/{shareId}/settle", Map.of("shareId","13"))));
        assertEquals(404, status(request("DELETE", "/api/trips/expenses/{expenseId}", Map.of("expenseId","88"))));
        assertEquals(404, status(request("POST", "/api/trips/expenses/shares/{shareId}/settle", Map.of("shareId","88"))));
        role(5L, "VIEWER");
        assertEquals(403, status(request("POST", "/api/trips/expenses/shares/{shareId}/settle", Map.of("shareId","13"))));
    }
}
