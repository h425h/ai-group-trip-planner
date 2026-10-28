package com.example.demo.repository;

import com.example.demo.model.Expense;
import com.example.demo.model.Trip;
import com.example.demo.model.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jpa.test.autoconfigure.TestEntityManager;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

@DataJpaTest
class ExpenseRepositoryTest {

    @Autowired private TestEntityManager em;
    @Autowired private ExpenseRepository expenseRepository;

    private User createUser(String name, String email) {
        return em.persistAndFlush(User.builder()
                .name(name).email(email).password("hash").build());
    }

    private Trip createTrip(String city) {
        return em.persistAndFlush(Trip.builder().city(city).title(city + " trip").build());
    }

    @Test
    void findByTripIdOrderByCreatedAtDesc_shouldReturnTripExpenses() {
        User alice = createUser("Alice", "alice@test.com");
        Trip t1 = createTrip("Tokyo");
        Trip t2 = createTrip("Paris");

        em.persistAndFlush(Expense.builder().trip(t1).paidBy(alice)
                .amount(new BigDecimal("50.00")).category("Food").build());
        em.persistAndFlush(Expense.builder().trip(t1).paidBy(alice)
                .amount(new BigDecimal("30.00")).category("Transport").build());
        em.persistAndFlush(Expense.builder().trip(t2).paidBy(alice)
                .amount(new BigDecimal("100.00")).category("Hotel").build());

        List<Expense> result = expenseRepository.findByTripIdOrderByCreatedAtDesc(t1.getId());
        assertEquals(2, result.size());
    }

    @Test
    void findByTripIdOrderByCreatedAtDesc_shouldReturnEmpty_whenNoExpenses() {
        Trip trip = createTrip("Tokyo");

        List<Expense> result = expenseRepository.findByTripIdOrderByCreatedAtDesc(trip.getId());
        assertTrue(result.isEmpty());
    }
}
