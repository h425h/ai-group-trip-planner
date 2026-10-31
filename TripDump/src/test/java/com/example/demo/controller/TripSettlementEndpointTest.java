package com.example.demo.controller;

import com.example.demo.service.ExpenseService;
import jakarta.servlet.http.HttpSession;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.ResponseEntity;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TripSettlementEndpointTest {
    @Mock ExpenseService expenseService;
    @InjectMocks TripController controller;

    @Test
    void legacySettleEndpointDoesNotFalselyClaimRepayment() {
        HttpSession session = mock(HttpSession.class);
        when(session.getAttribute("userId")).thenReturn(1L);

        ResponseEntity<?> response = controller.settleShare(8L, session);

        assertEquals(410, response.getStatusCode().value());
        assertInstanceOf(Map.class, response.getBody());
        assertTrue(((Map<?, ?>) response.getBody()).get("error").toString().contains("Record a Payment"));
        verifyNoInteractions(expenseService);
    }

    @Test
    void legacySettleEndpointRejectsUnauthenticatedCall() {
        HttpSession session = mock(HttpSession.class);

        ResponseEntity<?> response = controller.settleShare(8L, session);

        assertEquals(401, response.getStatusCode().value());
        verifyNoInteractions(expenseService);
    }
}
