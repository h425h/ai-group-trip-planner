package com.example.demo.config;

import com.example.demo.repository.ExpenseRepository;
import com.example.demo.repository.ExpenseShareRepository;
import com.example.demo.repository.ItineraryStopRepository;
import com.example.demo.repository.TripMemberRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

import java.net.URI;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class TripAccessInterceptor implements HandlerInterceptor {
    private final TripMemberRepository members;
    private final ItineraryStopRepository stops;
    private final ExpenseRepository expenses;
    private final ExpenseShareRepository shares;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        boolean write = !request.getMethod().equals("GET") && !request.getMethod().equals("HEAD") && !request.getMethod().equals("OPTIONS");
        if (write && request.getHeader("Origin") != null) {
            try {
                URI origin = URI.create(request.getHeader("Origin"));
                int port = origin.getPort() < 0 ? ("https".equals(origin.getScheme()) ? 443 : 80) : origin.getPort();
                if (!request.getServerName().equalsIgnoreCase(origin.getHost()) || request.getServerPort() != port
                        || !request.getScheme().equals(origin.getScheme())) return reject(response, 403, "This request must come from TripDump.");
            } catch (IllegalArgumentException e) { return reject(response, 403, "Invalid request origin."); }
        }

        // Use the same normalized route and decoded variables as Spring's controller dispatch.
        // Raw URIs differ for percent encoding, matrix parameters, and servlet context paths.
        Object matchedPattern = request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);
        if (matchedPattern == null) return reject(response, 404, "API endpoint not found.");
        String route = matchedPattern.toString();
        if (route.startsWith("/api/auth/")) return true;
        HttpSession session = request.getSession(false);
        Object sessionUser = session == null ? null : session.getAttribute("userId");
        if (!(sessionUser instanceof Long userId)) return reject(response, 401, "Please sign in to continue.");
        if (!route.startsWith("/api/trips")) return true;

        Object mappedVariables = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        Map<?, ?> variables = mappedVariables instanceof Map<?, ?> map ? map : Map.of();
        try {
            Long pathTripId = route.startsWith("/api/trips/{id}") ? requiredId(variables, "id") : null;
            Long resourceTripId = null;
            boolean resourceWriteNeedsEditor = false;
            if (route.contains("/itinerary/") && (variables.containsKey("stopId") || variables.containsKey("itemId"))) {
                Long stopId = requiredId(variables, variables.containsKey("stopId") ? "stopId" : "itemId");
                var stop = stops.findById(stopId);
                if (stop.isEmpty()) return reject(response, 404, "Activity not found.");
                resourceTripId = stop.get().getTrip().getId();
                resourceWriteNeedsEditor = true;
            } else if (route.startsWith("/api/trips/expenses/") && variables.containsKey("expenseId")) {
                var expense = expenses.findById(requiredId(variables, "expenseId"));
                if (expense.isEmpty()) return reject(response, 404, "Expense not found.");
                resourceTripId = expense.get().getTrip().getId();
                resourceWriteNeedsEditor = true;
            } else if (route.startsWith("/api/trips/expenses/shares/") && variables.containsKey("shareId")) {
                var share = shares.findById(requiredId(variables, "shareId"));
                if (share.isEmpty()) return reject(response, 404, "Expense share not found.");
                resourceTripId = share.get().getExpense().getTrip().getId();
                resourceWriteNeedsEditor = true;
            }
            if (pathTripId != null && resourceTripId != null && !pathTripId.equals(resourceTripId)) {
                return reject(response, 404, "Activity not found in this trip.");
            }
            Long tripId = resourceTripId != null ? resourceTripId : pathTripId;
            if (tripId == null) return true;
            var membership = members.findByTripIdAndUserId(tripId, userId);
            if (membership.isEmpty()) return reject(response, 403, "You are not a member of this trip.");
            if (write && route.equals("/api/trips/{id}") && !"OWNER".equals(membership.get().getRole())) {
                return reject(response, 403, "Only the trip owner can change trip details.");
            }
            boolean changesContent = resourceWriteNeedsEditor || route.contains("/stops") || route.contains("/itinerary")
                    || route.contains("/starter-pack") || route.contains("/inspirations") || route.contains("/expenses") || route.endsWith("/toggle-owed");
            if (write && changesContent && "VIEWER".equals(membership.get().getRole())) {
                return reject(response, 403, "View-only members cannot change trip content.");
            }
            return true;
        } catch (IllegalArgumentException e) {
            return reject(response, 400, "Invalid resource identifier.");
        }
    }

    private static Long requiredId(Map<?, ?> variables, String name) {
        Object value = variables.get(name);
        if (value == null) throw new IllegalArgumentException("Missing identifier");
        long id = Long.parseLong(value.toString());
        if (id <= 0) throw new IllegalArgumentException("Invalid identifier");
        return id;
    }

    private boolean reject(HttpServletResponse response, int status, String message) throws Exception {
        response.setStatus(status);
        response.setContentType("application/json");
        response.getWriter().write("{\"error\":\"" + message + "\"}");
        return false;
    }
}
