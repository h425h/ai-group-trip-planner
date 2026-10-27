package com.example.demo.service;

import com.example.demo.dto.CustomShareInput;
import com.example.demo.model.*;
import com.example.demo.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class ExpenseServiceTest {

    @Mock private ExpenseRepository expenseRepository;
    @Mock private ExpenseShareRepository expenseShareRepository;
    @Mock private TripRepository tripRepository;
    @Mock private TripMemberRepository tripMemberRepository;
    @Mock private UserRepository userRepository;

    @InjectMocks private ExpenseService expenseService;

    private Trip trip;
    private User alice;
    private User bob;
    private User charlie;
    private TripMember memberAlice;
    private TripMember memberBob;
    private TripMember memberCharlie;
    private TripMember viewerMember;

    @BeforeEach
    void setUp() {
        trip = Trip.builder().id(1L).city("Tokyo").title("Tokyo trip").currency("USD").build();
        alice = User.builder().id(1L).name("Alice").email("alice@test.com").build();
        bob = User.builder().id(2L).name("Bob").email("bob@test.com").build();
        charlie = User.builder().id(3L).name("Charlie").email("charlie@test.com").build();
        memberAlice = TripMember.builder().id(10L).trip(trip).user(alice).role("OWNER").build();
        memberBob = TripMember.builder().id(11L).trip(trip).user(bob).role("EDITOR").build();
        memberCharlie = TripMember.builder().id(12L).trip(trip).user(charlie).role("EDITOR").build();
        viewerMember = TripMember.builder().id(13L).trip(trip).user(User.builder().id(4L).name("Viewer").build()).role("VIEWER").build();
    }

    private void stubCallerAndPaidBy(Long callerId, TripMember callerMember, Long paidById, TripMember paidByMember) {
        when(tripRepository.findById(1L)).thenReturn(Optional.of(trip));
        when(tripMemberRepository.findByTripIdAndUserId(1L, callerId)).thenReturn(Optional.of(callerMember));
        when(tripMemberRepository.findByTripIdAndUserId(1L, paidById)).thenReturn(Optional.of(paidByMember));
        when(userRepository.findById(paidById)).thenReturn(Optional.of(paidByMember.getUser()));
    }

    private void stubExpenseSave() {
        when(expenseRepository.save(any())).thenAnswer(inv -> {
            Expense e = inv.getArgument(0);
            e.setId(100L);
            return e;
        });
    }

    @Test
    void addExpense_shouldSplitEqually() {
        stubCallerAndPaidBy(1L, memberAlice, 1L, memberAlice);
        stubExpenseSave();
        when(tripMemberRepository.findByTripId(1L)).thenReturn(List.of(memberAlice, memberBob, memberCharlie));

        Expense result = expenseService.addExpense(1L, 1L, 1L, new BigDecimal("90.00"), "USD", "Food", "Dinner", null, null);

        assertNotNull(result);
        assertEquals(new BigDecimal("90.00"), result.getAmount());
        verify(expenseShareRepository, times(3)).save(any(ExpenseShare.class));
    }

    @Test
    void addExpense_shouldDistributeRemainderCents() {
        stubCallerAndPaidBy(1L, memberAlice, 1L, memberAlice);
        stubExpenseSave();
        when(tripMemberRepository.findByTripId(1L)).thenReturn(List.of(memberAlice, memberBob, memberCharlie));

        expenseService.addExpense(1L, 1L, 1L, new BigDecimal("10.00"), "USD", "Food", "Snack", null, null);

        ArgumentCaptor<ExpenseShare> captor = ArgumentCaptor.forClass(ExpenseShare.class);
        verify(expenseShareRepository, times(3)).save(captor.capture());
        List<ExpenseShare> shares = captor.getAllValues();

        BigDecimal total = shares.stream().map(ExpenseShare::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(0, new BigDecimal("10.00").compareTo(total));
        assertEquals(0, new BigDecimal("3.34").compareTo(shares.get(0).getAmount()));
        assertEquals(0, new BigDecimal("3.33").compareTo(shares.get(1).getAmount()));
        assertEquals(0, new BigDecimal("3.33").compareTo(shares.get(2).getAmount()));
    }

    @Test
    void addExpense_shouldDistributeThreeWaySplitOf100() {
        stubCallerAndPaidBy(1L, memberAlice, 1L, memberAlice);
        stubExpenseSave();
        when(tripMemberRepository.findByTripId(1L)).thenReturn(List.of(memberAlice, memberBob, memberCharlie));

        expenseService.addExpense(1L, 1L, 1L, new BigDecimal("100.00"), "USD", "Food", "Dinner", null, null);

        ArgumentCaptor<ExpenseShare> captor = ArgumentCaptor.forClass(ExpenseShare.class);
        verify(expenseShareRepository, times(3)).save(captor.capture());
        List<ExpenseShare> shares = captor.getAllValues();

        BigDecimal total = shares.stream().map(ExpenseShare::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(0, new BigDecimal("100.00").compareTo(total));
        assertEquals(0, new BigDecimal("33.34").compareTo(shares.get(0).getAmount()));
        assertEquals(0, new BigDecimal("33.33").compareTo(shares.get(1).getAmount()));
        assertEquals(0, new BigDecimal("33.33").compareTo(shares.get(2).getAmount()));
    }

    @Test
    void addExpense_shouldHandleMinimalAmount() {
        stubCallerAndPaidBy(1L, memberAlice, 1L, memberAlice);
        stubExpenseSave();
        when(tripMemberRepository.findByTripId(1L)).thenReturn(List.of(memberAlice));

        Expense result = expenseService.addExpense(1L, 1L, 1L, new BigDecimal("0.01"), "USD", "Food", "desc", null, null);

        assertNotNull(result);
        ArgumentCaptor<ExpenseShare> captor = ArgumentCaptor.forClass(ExpenseShare.class);
        verify(expenseShareRepository).save(captor.capture());
        assertEquals(0, new BigDecimal("0.01").compareTo(captor.getValue().getAmount()));
    }

    @Test
    void addExpense_shouldThrow_whenAmountZero() {
        assertThrows(IllegalArgumentException.class, () ->
                expenseService.addExpense(1L, 1L, 1L, BigDecimal.ZERO, "USD", "Food", "Dinner", null, null));
    }

    @Test
    void addExpense_shouldThrow_whenAmountNegative() {
        assertThrows(IllegalArgumentException.class, () ->
                expenseService.addExpense(1L, 1L, 1L, new BigDecimal("-5.00"), "USD", "Food", "Dinner", null, null));
    }

    @Test
    void addExpense_shouldThrow_whenAmountNull() {
        assertThrows(IllegalArgumentException.class, () ->
                expenseService.addExpense(1L, 1L, 1L, null, "USD", "Food", "Dinner", null, null));
    }

    @Test
    void addExpense_shouldThrow_whenCategoryBlank() {
        assertThrows(IllegalArgumentException.class, () ->
                expenseService.addExpense(1L, 1L, 1L, new BigDecimal("10"), "USD", "", "desc", null, null));
    }

    @Test
    void addExpense_shouldThrow_whenCategoryNull() {
        assertThrows(IllegalArgumentException.class, () ->
                expenseService.addExpense(1L, 1L, 1L, new BigDecimal("10"), "USD", null, "desc", null, null));
    }

    @Test
    void addExpense_shouldAcceptBlankDescription() {
        stubCallerAndPaidBy(1L, memberAlice, 1L, memberAlice);
        stubExpenseSave();
        when(tripMemberRepository.findByTripId(1L)).thenReturn(List.of(memberAlice));

        Expense result = expenseService.addExpense(1L, 1L, 1L, new BigDecimal("10"), "USD", "Food", "", null, null);
        assertEquals("", result.getDescription());
    }

    @Test
    void addExpense_shouldAcceptNullDescription() {
        stubCallerAndPaidBy(1L, memberAlice, 1L, memberAlice);
        stubExpenseSave();
        when(tripMemberRepository.findByTripId(1L)).thenReturn(List.of(memberAlice));

        Expense result = expenseService.addExpense(1L, 1L, 1L, new BigDecimal("10"), "USD", "Food", null, null, null);
        assertNull(result.getDescription());
    }

    @Test
    void addExpense_shouldThrow_whenCurrencyMismatch() {
        when(tripRepository.findById(1L)).thenReturn(Optional.of(trip));
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L)).thenReturn(Optional.of(memberAlice));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class, () ->
                expenseService.addExpense(1L, 1L, 1L, new BigDecimal("10"), "EUR", "Food", "desc", null, null));
        assertTrue(ex.getMessage().contains("Currency mismatch"));
    }

    @Test
    void addExpense_shouldDefaultToTripCurrency_whenCurrencyNull() {
        stubCallerAndPaidBy(1L, memberAlice, 1L, memberAlice);
        stubExpenseSave();
        when(tripMemberRepository.findByTripId(1L)).thenReturn(List.of(memberAlice));

        Expense result = expenseService.addExpense(1L, 1L, 1L, new BigDecimal("10"), null, "Food", "desc", null, null);

        assertEquals("USD", result.getCurrency());
    }

    @Test
    void addExpense_shouldDefaultToUSD_whenTripCurrencyNull() {
        Trip nullCurrencyTrip = Trip.builder().id(1L).city("Tokyo").title("Tokyo").currency(null).build();
        when(tripRepository.findById(1L)).thenReturn(Optional.of(nullCurrencyTrip));
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L)).thenReturn(Optional.of(memberAlice));
        when(userRepository.findById(1L)).thenReturn(Optional.of(alice));
        stubExpenseSave();
        when(tripMemberRepository.findByTripId(1L)).thenReturn(List.of(memberAlice));

        Expense result = expenseService.addExpense(1L, 1L, 1L, new BigDecimal("10"), null, "Food", "desc", null, null);

        assertEquals("USD", result.getCurrency());
    }

    @Test
    void addExpense_shouldUseSplitAmong() {
        stubCallerAndPaidBy(1L, memberAlice, 1L, memberAlice);
        stubExpenseSave();
        when(tripMemberRepository.findByTripId(1L)).thenReturn(List.of(memberAlice, memberBob, memberCharlie));

        expenseService.addExpense(1L, 1L, 1L, new BigDecimal("20.00"), "USD", "Food", "desc", List.of(1L, 2L), null);

        verify(expenseShareRepository, times(2)).save(any(ExpenseShare.class));
    }

    @Test
    void addExpense_shouldThrow_whenSplitAmongContainsNonMember() {
        stubCallerAndPaidBy(1L, memberAlice, 1L, memberAlice);
        stubExpenseSave();
        when(tripMemberRepository.findByTripId(1L)).thenReturn(List.of(memberAlice, memberBob));

        assertThrows(IllegalArgumentException.class, () ->
                expenseService.addExpense(1L, 1L, 1L, new BigDecimal("20.00"), "USD", "Food", "desc", List.of(1L, 999L), null));
    }

    @Test
    void addExpense_shouldThrow_whenCallerNotMember() {
        when(tripRepository.findById(1L)).thenReturn(Optional.of(trip));
        when(tripMemberRepository.findByTripIdAndUserId(1L, 999L)).thenReturn(Optional.empty());

        assertThrows(IllegalStateException.class, () ->
                expenseService.addExpense(1L, 999L, 1L, new BigDecimal("10"), "USD", "Food", "desc", null, null));
    }

    @Test
    void addExpense_shouldThrow_whenCallerIsViewer() {
        when(tripRepository.findById(1L)).thenReturn(Optional.of(trip));
        when(tripMemberRepository.findByTripIdAndUserId(1L, 4L)).thenReturn(Optional.of(viewerMember));

        assertThrows(IllegalStateException.class, () ->
                expenseService.addExpense(1L, 4L, 1L, new BigDecimal("10"), "USD", "Food", "desc", null, null));
    }

    @Test
    void addExpense_shouldThrow_whenPaidByNotMember() {
        when(tripRepository.findById(1L)).thenReturn(Optional.of(trip));
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L)).thenReturn(Optional.of(memberAlice));
        when(tripMemberRepository.findByTripIdAndUserId(1L, 999L)).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class, () ->
                expenseService.addExpense(1L, 1L, 999L, new BigDecimal("10"), "USD", "Food", "desc", null, null));
    }

    @Test
    void addExpense_withCustomShares_shouldCreateShares() {
        stubCallerAndPaidBy(1L, memberAlice, 1L, memberAlice);
        stubExpenseSave();
        when(userRepository.findById(2L)).thenReturn(Optional.of(bob));
        when(tripMemberRepository.findByTripIdAndUserId(1L, 2L)).thenReturn(Optional.of(memberBob));

        List<CustomShareInput> customShares = List.of(
                new CustomShareInput(1L, new BigDecimal("60.00")),
                new CustomShareInput(2L, new BigDecimal("40.00"))
        );

        Expense result = expenseService.addExpense(1L, 1L, 1L, new BigDecimal("100.00"), "USD", "Hotel", "desc", null, customShares);

        assertNotNull(result);
        verify(expenseShareRepository, times(2)).save(any(ExpenseShare.class));
    }

    @Test
    void addExpense_shouldThrow_whenCustomSharesDontSumToAmount() {
        stubCallerAndPaidBy(1L, memberAlice, 1L, memberAlice);
        stubExpenseSave();
        when(tripMemberRepository.findByTripIdAndUserId(1L, 2L)).thenReturn(Optional.of(memberBob));

        List<CustomShareInput> customShares = List.of(
                new CustomShareInput(1L, new BigDecimal("50.00")),
                new CustomShareInput(2L, new BigDecimal("30.00"))
        );

        assertThrows(IllegalArgumentException.class, () ->
                expenseService.addExpense(1L, 1L, 1L, new BigDecimal("100.00"), "USD", "Hotel", "desc", null, customShares));
    }

    @Test
    void addExpense_shouldThrow_whenCustomSharesSumOffByOneCent() {
        stubCallerAndPaidBy(1L, memberAlice, 1L, memberAlice);
        stubExpenseSave();
        when(tripMemberRepository.findByTripIdAndUserId(1L, 2L)).thenReturn(Optional.of(memberBob));

        List<CustomShareInput> customShares = List.of(
                new CustomShareInput(1L, new BigDecimal("50.00")),
                new CustomShareInput(2L, new BigDecimal("49.99"))
        );

        assertThrows(IllegalArgumentException.class, () ->
                expenseService.addExpense(1L, 1L, 1L, new BigDecimal("100.00"), "USD", "Hotel", "desc", null, customShares));
    }

    @Test
    void addExpense_shouldThrow_whenCustomShareHasDuplicateUserId() {
        stubCallerAndPaidBy(1L, memberAlice, 1L, memberAlice);
        stubExpenseSave();
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L)).thenReturn(Optional.of(memberAlice));

        List<CustomShareInput> customShares = List.of(
                new CustomShareInput(1L, new BigDecimal("50.00")),
                new CustomShareInput(1L, new BigDecimal("50.00"))
        );

        assertThrows(IllegalArgumentException.class, () ->
                expenseService.addExpense(1L, 1L, 1L, new BigDecimal("100.00"), "USD", "Hotel", "desc", null, customShares));
    }

    @Test
    void addExpense_shouldThrow_whenCustomShareAmountNegative() {
        stubCallerAndPaidBy(1L, memberAlice, 1L, memberAlice);
        stubExpenseSave();
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L)).thenReturn(Optional.of(memberAlice));

        List<CustomShareInput> customShares = List.of(
                new CustomShareInput(1L, new BigDecimal("-10.00"))
        );

        assertThrows(IllegalArgumentException.class, () ->
                expenseService.addExpense(1L, 1L, 1L, new BigDecimal("100.00"), "USD", "Hotel", "desc", null, customShares));
    }

    @Test
    void addExpense_shouldThrow_whenCustomShareAmountZero() {
        stubCallerAndPaidBy(1L, memberAlice, 1L, memberAlice);
        stubExpenseSave();
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L)).thenReturn(Optional.of(memberAlice));

        List<CustomShareInput> customShares = List.of(
                new CustomShareInput(1L, new BigDecimal("0.00"))
        );

        assertThrows(IllegalArgumentException.class, () ->
                expenseService.addExpense(1L, 1L, 1L, new BigDecimal("100.00"), "USD", "Hotel", "desc", null, customShares));
    }

    @Test
    void addExpense_shouldThrow_whenCustomShareHasMoreThan2DecimalPlaces() {
        stubCallerAndPaidBy(1L, memberAlice, 1L, memberAlice);
        stubExpenseSave();
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L)).thenReturn(Optional.of(memberAlice));

        List<CustomShareInput> customShares = List.of(
                new CustomShareInput(1L, new BigDecimal("33.333"))
        );

        assertThrows(IllegalArgumentException.class, () ->
                expenseService.addExpense(1L, 1L, 1L, new BigDecimal("100.00"), "USD", "Hotel", "desc", null, customShares));
    }

    @Test
    void addExpense_shouldThrow_whenCustomShareUserNotMember() {
        stubCallerAndPaidBy(1L, memberAlice, 1L, memberAlice);
        stubExpenseSave();
        when(tripMemberRepository.findByTripIdAndUserId(1L, 999L)).thenReturn(Optional.empty());

        List<CustomShareInput> customShares = List.of(
                new CustomShareInput(999L, new BigDecimal("100.00"))
        );

        assertThrows(IllegalArgumentException.class, () ->
                expenseService.addExpense(1L, 1L, 1L, new BigDecimal("100.00"), "USD", "Hotel", "desc", null, customShares));
    }

    @Test
    void addExpense_shouldThrow_whenBothSplitAmongAndCustomShares() {
        List<CustomShareInput> customShares = List.of(
                new CustomShareInput(1L, new BigDecimal("50.00")),
                new CustomShareInput(2L, new BigDecimal("50.00"))
        );
        assertThrows(IllegalArgumentException.class, () ->
                expenseService.addExpense(1L, 1L, 1L, new BigDecimal("100.00"), "USD", "Food", "desc",
                        List.of(1L, 2L), customShares));
    }

    @Test
    void addExpense_shouldThrow_whenTripNotFound() {
        when(tripRepository.findById(999L)).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class, () ->
                expenseService.addExpense(999L, 1L, 1L, new BigDecimal("10"), "USD", "Food", "desc", null, null));
    }

    @Test
    void deleteExpense_shouldDeleteSharesAndExpense() {
        Expense expense = Expense.builder().id(100L).trip(trip).build();
        when(expenseRepository.findById(100L)).thenReturn(Optional.of(expense));
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L)).thenReturn(Optional.of(memberAlice));

        expenseService.deleteExpense(100L, 1L);

        verify(expenseShareRepository).deleteByExpenseId(100L);
        verify(expenseRepository).deleteById(100L);
    }

    @Test
    void deleteExpense_shouldThrow_whenNotMember() {
        Expense expense = Expense.builder().id(100L).trip(trip).build();
        when(expenseRepository.findById(100L)).thenReturn(Optional.of(expense));
        when(tripMemberRepository.findByTripIdAndUserId(1L, 99L)).thenReturn(Optional.empty());

        assertThrows(IllegalStateException.class, () -> expenseService.deleteExpense(100L, 99L));
    }

    @Test
    void deleteExpense_shouldThrow_whenExpenseNotFound() {
        when(expenseRepository.findById(999L)).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class, () -> expenseService.deleteExpense(999L, 1L));
    }

    @Test
    void settleShare_shouldMarkSettled() {
        Expense expense = Expense.builder().id(10L).trip(trip).build();
        ExpenseShare share = ExpenseShare.builder().id(1L).expense(expense).settled(false).build();
        when(expenseShareRepository.findById(1L)).thenReturn(Optional.of(share));
        when(tripMemberRepository.findByTripIdAndUserId(1L, 1L)).thenReturn(Optional.of(memberAlice));

        expenseService.settleShare(1L, 1L);

        assertTrue(share.isSettled());
        verify(expenseShareRepository).save(share);
    }

    @Test
    void settleShare_shouldThrow_whenNotFound() {
        when(expenseShareRepository.findById(999L)).thenReturn(Optional.empty());

        assertThrows(IllegalArgumentException.class, () -> expenseService.settleShare(999L, 1L));
    }

    @Test
    void settleShare_shouldThrow_whenNotMember() {
        Expense expense = Expense.builder().id(10L).trip(trip).build();
        ExpenseShare share = ExpenseShare.builder().id(1L).expense(expense).settled(false).build();
        when(expenseShareRepository.findById(1L)).thenReturn(Optional.of(share));
        when(tripMemberRepository.findByTripIdAndUserId(1L, 99L)).thenReturn(Optional.empty());

        assertThrows(IllegalStateException.class, () -> expenseService.settleShare(1L, 99L));
    }

    @Test
    void getBalances_shouldCalculateCorrectly() {
        Expense e1 = Expense.builder().id(1L).trip(trip).paidBy(alice).amount(new BigDecimal("90")).category("Food").build();
        when(expenseRepository.findByTripIdOrderByCreatedAtDesc(1L)).thenReturn(List.of(e1));
        when(tripMemberRepository.findByTripId(1L)).thenReturn(List.of(memberAlice, memberBob, memberCharlie));

        ExpenseShare s1 = ExpenseShare.builder().expense(e1).user(alice).amount(new BigDecimal("30")).build();
        ExpenseShare s2 = ExpenseShare.builder().expense(e1).user(bob).amount(new BigDecimal("30")).build();
        ExpenseShare s3 = ExpenseShare.builder().expense(e1).user(charlie).amount(new BigDecimal("30")).build();
        when(expenseShareRepository.findByExpenseId(1L)).thenReturn(List.of(s1, s2, s3));

        Map<String, Object> result = expenseService.getBalances(1L);

        assertEquals(0, new BigDecimal("90").compareTo((BigDecimal) result.get("total")));
        assertNotNull(result.get("balances"));
        assertNotNull(result.get("categoryTotals"));
    }
}
