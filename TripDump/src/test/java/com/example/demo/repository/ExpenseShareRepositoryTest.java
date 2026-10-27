package com.example.demo.repository;

import com.example.demo.model.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
class ExpenseShareRepositoryTest {

    @Autowired private TestEntityManager em;
    @Autowired private ExpenseShareRepository expenseShareRepository;

    private User createUser(String name, String email) {
        return em.persistAndFlush(User.builder()
                .name(name).email(email).password("hash").build());
    }

    private Trip createTrip(String city) {
        return em.persistAndFlush(Trip.builder().city(city).title(city + " trip").build());
    }

    private Expense createExpense(Trip trip, User paidBy, String amount) {
        return em.persistAndFlush(Expense.builder().trip(trip).paidBy(paidBy)
                .amount(new BigDecimal(amount)).category("Food").build());
    }

    @Test
    void findByExpenseId_shouldReturnSharesForExpense() {
        User alice = createUser("Alice", "alice@test.com");
        User bob = createUser("Bob", "bob@test.com");
        Trip trip = createTrip("Tokyo");
        Expense expense = createExpense(trip, alice, "60.00");

        em.persistAndFlush(ExpenseShare.builder().expense(expense).user(alice)
                .amount(new BigDecimal("30.00")).build());
        em.persistAndFlush(ExpenseShare.builder().expense(expense).user(bob)
                .amount(new BigDecimal("30.00")).build());

        List<ExpenseShare> result = expenseShareRepository.findByExpenseId(expense.getId());
        assertEquals(2, result.size());
    }

    @Test
    void findByExpenseId_shouldReturnEmpty_whenNoShares() {
        User alice = createUser("Alice", "alice@test.com");
        Trip trip = createTrip("Tokyo");
        Expense expense = createExpense(trip, alice, "50.00");

        List<ExpenseShare> result = expenseShareRepository.findByExpenseId(expense.getId());
        assertTrue(result.isEmpty());
    }

    @Test
    void deleteByExpenseId_shouldRemoveAllSharesForExpense() {
        User alice = createUser("Alice", "alice@test.com");
        User bob = createUser("Bob", "bob@test.com");
        Trip trip = createTrip("Tokyo");
        Expense e1 = createExpense(trip, alice, "60.00");
        Expense e2 = createExpense(trip, alice, "40.00");

        em.persistAndFlush(ExpenseShare.builder().expense(e1).user(alice)
                .amount(new BigDecimal("30.00")).build());
        em.persistAndFlush(ExpenseShare.builder().expense(e1).user(bob)
                .amount(new BigDecimal("30.00")).build());
        em.persistAndFlush(ExpenseShare.builder().expense(e2).user(alice)
                .amount(new BigDecimal("40.00")).build());

        expenseShareRepository.deleteByExpenseId(e1.getId());
        em.flush();

        assertTrue(expenseShareRepository.findByExpenseId(e1.getId()).isEmpty());
        assertEquals(1, expenseShareRepository.findByExpenseId(e2.getId()).size());
    }

    @Test
    void deleteByUserId_shouldRemoveAllSharesForUser() {
        User alice = createUser("Alice", "alice@test.com");
        User bob = createUser("Bob", "bob@test.com");
        Trip trip = createTrip("Tokyo");
        Expense expense = createExpense(trip, alice, "60.00");

        em.persistAndFlush(ExpenseShare.builder().expense(expense).user(alice)
                .amount(new BigDecimal("30.00")).build());
        em.persistAndFlush(ExpenseShare.builder().expense(expense).user(bob)
                .amount(new BigDecimal("30.00")).build());

        expenseShareRepository.deleteByUserId(alice.getId());
        em.flush();

        List<ExpenseShare> remaining = expenseShareRepository.findByExpenseId(expense.getId());
        assertEquals(1, remaining.size());
        assertEquals(bob.getId(), remaining.get(0).getUser().getId());
    }

    @Test
    void uniqueConstraint_shouldPreventDuplicateShareForSameExpenseAndUser() {
        User alice = createUser("Alice", "alice@test.com");
        Trip trip = createTrip("Tokyo");
        Expense expense = createExpense(trip, alice, "60.00");

        em.persistAndFlush(ExpenseShare.builder().expense(expense).user(alice)
                .amount(new BigDecimal("30.00")).build());

        assertThrows(Exception.class, () ->
                em.persistAndFlush(ExpenseShare.builder().expense(expense).user(alice)
                        .amount(new BigDecimal("30.00")).build()));
    }
}
