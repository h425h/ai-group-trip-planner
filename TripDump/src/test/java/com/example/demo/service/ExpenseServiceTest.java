package com.example.demo.service;

import com.example.demo.dto.CustomShareInput;
import com.example.demo.model.Expense;
import com.example.demo.model.ExpenseShare;
import com.example.demo.model.Trip;
import com.example.demo.model.TripMember;
import com.example.demo.model.User;
import com.example.demo.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ExpenseServiceTest {
    @Mock ExpenseRepository expenses;
    @Mock ExpenseShareRepository shares;
    @Mock TripRepository trips;
    @Mock TripMemberRepository memberships;
    @Mock UserRepository users;
    @InjectMocks ExpenseService service;

    private Trip trip;
    private User alice, bob, charlie;

    @BeforeEach
    void fixture() {
        trip = Trip.builder().id(7L).budget("A$2,000 pp").build();
        alice = User.builder().id(1L).name("Alice").build();
        bob = User.builder().id(2L).name("Bob").build();
        charlie = User.builder().id(3L).name("Charlie").build();
        when(trips.findById(7L)).thenReturn(Optional.of(trip));
        when(memberships.findByTripId(7L)).thenReturn(List.of(member(charlie), member(alice), member(bob)));
    }

    @Test
    void unevenSplitPreservesEveryCentAndUsesStableMemberOrder() {
        when(expenses.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        Expense expense = service.addExpense(7L, 1L, new BigDecimal("100"), "AUD", "Food", "Dinner", null);
        ArgumentCaptor<ExpenseShare> saved = ArgumentCaptor.forClass(ExpenseShare.class);
        verify(shares, times(3)).save(saved.capture());
        assertEquals(List.of(1L, 2L, 3L), saved.getAllValues().stream().map(share -> share.getUser().getId()).toList());
        assertEquals(List.of(new BigDecimal("33.34"), new BigDecimal("33.33"), new BigDecimal("33.33")), saved.getAllValues().stream().map(ExpenseShare::getAmount).toList());
        assertEquals(expense.getAmount(), saved.getAllValues().stream().map(ExpenseShare::getAmount).reduce(new BigDecimal("0.00"), BigDecimal::add));
    }

    @Test
    void oneCentCanBeSharedWithoutInventingMoney() {
        when(expenses.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        service.addExpense(7L, 1L, new BigDecimal("0.01"), "AUD", "Food", null, null);
        ArgumentCaptor<ExpenseShare> saved = ArgumentCaptor.forClass(ExpenseShare.class);
        verify(shares, times(3)).save(saved.capture());
        assertEquals(List.of(new BigDecimal("0.01"), new BigDecimal("0.00"), new BigDecimal("0.00")), saved.getAllValues().stream().map(ExpenseShare::getAmount).toList());
    }

    @Test
    void yenSplitsIntoWholeYen() {
        when(expenses.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        service.addExpense(7L, 1L, new BigDecimal("100"), "JPY", "Food", null, null);
        ArgumentCaptor<ExpenseShare> saved = ArgumentCaptor.forClass(ExpenseShare.class);
        verify(shares, times(3)).save(saved.capture());
        assertEquals(List.of(new BigDecimal("34.00"), new BigDecimal("33.00"), new BigDecimal("33.00")), saved.getAllValues().stream().map(ExpenseShare::getAmount).toList());
    }

    @ParameterizedTest
    @CsvSource({"0,AUD", "-1,AUD", "0.001,AUD", "100000000,AUD", "0.5,JPY"})
    void rejectsInvalidAmountsBeforeSaving(String amount, String currency) {
        assertThrows(IllegalArgumentException.class, () -> service.addExpense(7L, 1L, new BigDecimal(amount), currency, "Food", null, null));
        verify(expenses, never()).save(any());
        verifyNoInteractions(shares);
    }

    @Test
    void rejectsPayerOutsideTheTrip() {
        assertThrows(IllegalArgumentException.class, () -> service.addExpense(7L, 99L, BigDecimal.TEN, "AUD", "Food", null, null));
        verify(expenses, never()).save(any());
    }

    @Test
    void rejectsUnknownSplitMemberRatherThanSilentlyChargingEveryone() {
        assertThrows(IllegalArgumentException.class, () -> service.addExpense(7L, 1L, BigDecimal.TEN, "AUD", "Food", null, List.of(2L, 99L)));
        verify(expenses, never()).save(any());
    }

    @Test
    void rejectsAnExplicitEmptySplit() {
        assertThrows(IllegalArgumentException.class, () -> service.addExpense(7L, 1L, BigDecimal.TEN, "AUD", "Food", null, List.of()));
        verify(expenses, never()).save(any());
    }

    @Test
    void deduplicatesSelectedMembers() {
        when(expenses.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        service.addExpense(7L, 1L, BigDecimal.TEN, "AUD", "Food", null, List.of(2L, 2L));
        ArgumentCaptor<ExpenseShare> saved = ArgumentCaptor.forClass(ExpenseShare.class);
        verify(shares).save(saved.capture());
        assertEquals(2L, saved.getValue().getUser().getId());
        assertEquals(new BigDecimal("10.00"), saved.getValue().getAmount());
    }

    @Test
    void rejectsPaymentsToSelfOrMultipleRecipients() {
        assertThrows(IllegalArgumentException.class, () -> service.addExpense(7L, 1L, BigDecimal.TEN, "AUD", "SETTLEMENT", null, List.of(1L)));
        assertThrows(IllegalArgumentException.class, () -> service.addExpense(7L, 1L, BigDecimal.TEN, "AUD", "SETTLEMENT", null, List.of(2L, 3L)));
        verify(expenses, never()).save(any());
    }

    @Test
    void rejectsMixingCurrenciesInOneLedger() {
        when(expenses.findByTripIdOrderByCreatedAtDesc(7L)).thenReturn(List.of(expense(11L, alice, "30.00", "Food", "AUD")));
        IllegalArgumentException error = assertThrows(IllegalArgumentException.class, () -> service.addExpense(7L, 1L, BigDecimal.TEN, "USD", "Food", null, null));
        assertTrue(error.getMessage().contains("AUD"));
        verify(expenses, never()).save(any());
    }

    @Test
    void paymentChangesBalancesWithoutIncreasingTripSpending() {
        Expense dinner = expense(11L, alice, "60.00", "Food", "AUD");
        Expense repayment = expense(12L, bob, "20.00", "SETTLEMENT", "AUD");
        when(expenses.findByTripIdOrderByCreatedAtDesc(7L)).thenReturn(List.of(repayment, dinner));
        when(shares.findByExpenseId(11L)).thenReturn(List.of(share(alice, "20.00"), share(bob, "20.00"), share(charlie, "20.00")));
        when(shares.findByExpenseId(12L)).thenReturn(List.of(share(alice, "20.00")));
        Map<String, Object> result = service.getBalances(7L);
        assertEquals(new BigDecimal("60.00"), result.get("total"));
        assertEquals(Map.of("Food", new BigDecimal("60.00")), result.get("categoryTotals"));
        assertEquals("AUD", result.get("currency"));
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> balances = (List<Map<String, Object>>) result.get("balances");
        assertEquals(new BigDecimal("20.00"), balance(balances, 1L));
        assertEquals(new BigDecimal("0.00"), balance(balances, 2L));
        assertEquals(new BigDecimal("-20.00"), balance(balances, 3L));
        assertEquals(new BigDecimal("0.00"), balances.stream().map(row -> (BigDecimal) row.get("net")).reduce(new BigDecimal("0.00"), BigDecimal::add));
    }

    @ParameterizedTest
    @CsvSource({"A$2000 pp,AUD", "$2000 pp,USD", "€2000 pp,EUR", "£2000 pp,GBP", "¥2000 pp,JPY", "NZ$2000 pp,NZD", "C$2000 pp,CAD", "S$2000 pp,SGD", "฿2000 pp,THB", "Rp2000 pp,IDR", "Budget TBD,AUD"})
    void emptyLedgerUsesTripBudgetCurrency(String budget, String expected) {
        trip.setBudget(budget);
        assertEquals(expected, service.getBalances(7L).get("currency"));
    }

    @Test
    void customSharesPersistExactAmountsWithoutChangingEqualSplitBehaviour() {
        when(expenses.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        service.addExpense(7L, 1L, new BigDecimal("70.00"), "AUD", "Food", "Dinner", null,
                List.of(new CustomShareInput(3L, new BigDecimal("55.50")),
                        new CustomShareInput(1L, new BigDecimal("14.50"))));
        ArgumentCaptor<ExpenseShare> captured = ArgumentCaptor.forClass(ExpenseShare.class);
        verify(shares, times(2)).save(captured.capture());
        assertEquals(List.of(1L, 3L), captured.getAllValues().stream().map(share -> share.getUser().getId()).toList());
        assertEquals(List.of(new BigDecimal("14.50"), new BigDecimal("55.50")),
                captured.getAllValues().stream().map(ExpenseShare::getAmount).toList());
    }

    @Test
    void invalidCustomSharesNeverCreateExpenses() {
        var cases = List.of(
                List.of(new CustomShareInput(1L, new BigDecimal("20.00"))), // does not sum to 30
                List.of(new CustomShareInput(1L, new BigDecimal("15.00")),
                        new CustomShareInput(1L, new BigDecimal("15.00"))), // duplicate
                List.of(new CustomShareInput(99L, new BigDecimal("30.00"))), // non-member
                List.of(new CustomShareInput(1L, new BigDecimal("0.00")),
                        new CustomShareInput(2L, new BigDecimal("30.00"))), // zero
                List.of(new CustomShareInput(2L, new BigDecimal("30.001"))) // fraction of cent
        );
        for (var custom : cases) {
            assertThrows(IllegalArgumentException.class,
                    () -> service.addExpense(7L, 1L, new BigDecimal("30.00"), "AUD", "Food", null, null, custom));
        }
        assertThrows(IllegalArgumentException.class,
                () -> service.addExpense(7L, 1L, new BigDecimal("30.00"), "AUD", "Food", null,
                        List.of(1L), List.of(new CustomShareInput(1L, new BigDecimal("30.00")))));
        verify(expenses, never()).save(any());
    }

    @Test
    void customSplitRespectsCurrenciesWithoutFractionalMinorUnits() {
        assertThrows(IllegalArgumentException.class,
                () -> service.addExpense(7L, 1L, new BigDecimal("30"), "JPY", "Food", null, null,
                        List.of(new CustomShareInput(1L, new BigDecimal("10.50")),
                                new CustomShareInput(2L, new BigDecimal("19.50")))));
        verify(expenses, never()).save(any());
    }

    private TripMember member(User user) { return TripMember.builder().trip(trip).user(user).build(); }
    private Expense expense(Long id, User payer, String amount, String category, String currency) {
        return Expense.builder().id(id).trip(trip).paidBy(payer).amount(new BigDecimal(amount)).category(category).currency(currency).build();
    }
    private ExpenseShare share(User user, String amount) { return ExpenseShare.builder().user(user).amount(new BigDecimal(amount)).build(); }
    private BigDecimal balance(List<Map<String, Object>> balances, Long id) {
        return (BigDecimal) balances.stream().filter(row -> id.equals(row.get("userId"))).findFirst().orElseThrow().get("net");
    }
}
