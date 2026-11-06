package com.example.demo.service;

import com.example.demo.dto.CustomShareInput;
import com.example.demo.model.*;
import com.example.demo.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;

import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/** Reject partially specified ledger records before any rows are saved. */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
class ExpenseMissingInputBranchesTest {
    @Mock ExpenseRepository expenses;
    @Mock ExpenseShareRepository shares;
    @Mock TripRepository trips;
    @Mock TripMemberRepository members;
    @Mock UserRepository users;
    @InjectMocks ExpenseService service;

    @BeforeEach void setup() {
        var trip = Trip.builder().id(1L).budget("A$100").build();
        User alice = User.builder().id(1L).name("Alice").build();
        User bob = User.builder().id(2L).name("Bob").build();
        when(trips.findById(1L)).thenReturn(Optional.of(trip));
        when(members.findByTripId(1L)).thenReturn(List.of(
                TripMember.builder().trip(trip).user(alice).build(),
                TripMember.builder().trip(trip).user(bob).build()));
        when(expenses.findByTripIdOrderByCreatedAtDesc(1L)).thenReturn(List.of());
        when(expenses.save(any())).thenAnswer(i -> i.getArgument(0));
    }

    private void invalid(BigDecimal amount, String currency, String category,
                         List<Long> split, List<CustomShareInput> custom) {
        assertThrows(IllegalArgumentException.class, () -> service.addExpense(
                1L, 1L, amount, currency, category, "Test", split, custom));
        verify(expenses, never()).save(any());
    }

    @Test void missingCategoryAmountAndInvalidCurrencyAreRejectedBeforeInsert() {
        invalid(BigDecimal.TEN, "AUD", null, null, null);
        invalid(BigDecimal.TEN, "AUD", "   ", null, null);
        invalid(null, "AUD", "FOOD", null, null);
        invalid(BigDecimal.TEN, "NOT-A-CURRENCY", "FOOD", null, null);
    }

    @Test void malformedCustomShareEntriesCannotBeSaved() {
        invalid(BigDecimal.TEN, "AUD", "FOOD", null,
                Arrays.asList((CustomShareInput)null));
        invalid(BigDecimal.TEN, "AUD", "FOOD", null,
                List.of(new CustomShareInput(null, BigDecimal.TEN)));
        invalid(BigDecimal.TEN, "AUD", "FOOD", null,
                List.of(new CustomShareInput(1L, null)));
    }

    @Test void emptyCustomSharesAreNotTreatedAsEqualSplit() {
        invalid(BigDecimal.TEN, "AUD", "FOOD", null, List.of());
    }

    @Test void settlementsRequireOneRecipientAndRejectCustomSplits() {
        invalid(BigDecimal.TEN, "AUD", "SETTLEMENT", null,
                List.of(new CustomShareInput(2L, BigDecimal.TEN)));
        var payment = service.addExpense(1L, 1L, BigDecimal.TEN, "AUD", " settlement ",
                "Repayment", List.of(2L));
        assertEquals("SETTLEMENT", payment.getCategory());
        verify(shares, times(1)).save(any());
    }

    @Test void defaultLedgerCurrencyCanBeUsedWhenCurrencyIsOmitted() {
        var expense = service.addExpense(1L, 1L, BigDecimal.TEN, null, "FOOD", "Lunch", null);
        assertEquals("AUD", expense.getCurrency());
        verify(shares, times(2)).save(any());
    }
}
