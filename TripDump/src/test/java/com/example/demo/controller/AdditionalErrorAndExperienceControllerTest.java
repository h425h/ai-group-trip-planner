package com.example.demo.controller;

import com.example.demo.service.*;
import jakarta.servlet.RequestDispatcher;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.web.server.ResponseStatusException;

import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class AdditionalErrorAndExperienceControllerTest {
    @Test void errorPageShowsStatusSpecificExplanations() {
        CustomErrorController controller = new CustomErrorController();
        MockHttpServletRequest request = new MockHttpServletRequest();
        for (int status : new int[]{403, 404, 500, 418}) {
            request.setAttribute(RequestDispatcher.ERROR_STATUS_CODE, status);
            String page = controller.handleError(request);
            assertTrue(page.contains(Integer.toString(status)));
            assertTrue(page.contains("TripDump"));
            assertTrue(page.contains("Back to TripDump"));
        }
    }

    @Test void starterPackControllerKeepsHttpErrorsAndSuccessfulResults() {
        DestinationService destinations = mock(DestinationService.class);
        TripExperienceService experiences = mock(TripExperienceService.class);
        TripExperienceController controller = new TripExperienceController(destinations, experiences);
        MockHttpSession session = new MockHttpSession();
        session.setAttribute("userId", 42L);
        var request = new TripExperienceService.StarterPackRequest("sydney", java.util.List.of("opera"), 1, "09:00");
        var result = new TripExperienceService.StarterPackResult(1, 0, java.util.List.of());
        when(experiences.addStarterPack(5L, 42L, request)).thenReturn(result)
                .thenThrow(new ResponseStatusException(HttpStatus.FORBIDDEN, "Not an editor"));
        assertEquals(200, controller.starterPack(5L, request, session).getStatusCode().value());
        var rejected = controller.starterPack(5L, request, session);
        assertEquals(403, rejected.getStatusCode().value());
        assertEquals("Not an editor", ((Map<?, ?>) rejected.getBody()).get("error"));
    }
}
