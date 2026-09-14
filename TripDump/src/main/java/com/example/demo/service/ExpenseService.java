package com.example.demo.service;

import com.example.demo.model.*;
import com.example.demo.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.*;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ExpenseService {

    private final ExpenseRepository expenseRepository;
    private final ExpenseShareRepository expenseShareRepository;
    private final TripRepository tripRepository;
    private final TripMemberRepository tripMemberRepository;
    private final UserRepository userRepository;

    public List<Expense> getExpenses(Long tripId) {
        return expenseRepository.findByTripIdOrderByCreatedAtDesc(tripId);
    }

    @Transactional
    public Expense addExpense(Long tripId, Long paidById, BigDecimal amount, String currency, String category, String description, List<Long> splitAmong) {
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new IllegalArgumentException("Trip not found"));
        User paidBy = userRepository.findById(paidById)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));

        Expense expense = Expense.builder()
                .trip(trip).paidBy(paidBy).amount(amount)
                .currency(currency != null ? currency : "USD")
                .category(category).description(description)
                .build();
        expense = expenseRepository.save(expense);

        List<TripMember> members = tripMemberRepository.findByTripId(tripId);
        List<TripMember> splitMembers;
        if (splitAmong != null && !splitAmong.isEmpty()) {
            Set<Long> splitSet = new HashSet<>(splitAmong);
            splitMembers = members.stream()
                    .filter(m -> splitSet.contains(m.getUser().getId()))
                    .toList();
            if (splitMembers.isEmpty()) {
                splitMembers = members;
            }
        } else {
            splitMembers = members;
        }

        BigDecimal share = amount.divide(BigDecimal.valueOf(splitMembers.size()), 2, RoundingMode.HALF_UP);

        for (TripMember m : splitMembers) {
            expenseShareRepository.save(ExpenseShare.builder()
                    .expense(expense).user(m.getUser())
                    .amount(share).settled(false)
                    .build());
        }
        return expense;
    }

    @Transactional
    public void deleteExpense(Long expenseId) {
        expenseShareRepository.deleteByExpenseId(expenseId);
        expenseRepository.deleteById(expenseId);
    }

    @Transactional
    public void settleShare(Long shareId) {
        ExpenseShare share = expenseShareRepository.findById(shareId)
                .orElseThrow(() -> new IllegalArgumentException("Share not found"));
        share.setSettled(true);
        expenseShareRepository.save(share);
    }

    public Map<String, Object> getBalances(Long tripId) {
        List<Expense> expenses = expenseRepository.findByTripIdOrderByCreatedAtDesc(tripId);
        List<TripMember> members = tripMemberRepository.findByTripId(tripId);

        BigDecimal total = expenses.stream().map(Expense::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);

        Map<String, BigDecimal> categoryTotals = expenses.stream()
                .collect(Collectors.groupingBy(Expense::getCategory,
                        Collectors.reducing(BigDecimal.ZERO, Expense::getAmount, BigDecimal::add)));

        Map<Long, BigDecimal> paid = new HashMap<>();
        Map<Long, BigDecimal> owed = new HashMap<>();
        for (TripMember m : members) {
            paid.put(m.getUser().getId(), BigDecimal.ZERO);
            owed.put(m.getUser().getId(), BigDecimal.ZERO);
        }

        for (Expense e : expenses) {
            paid.merge(e.getPaidBy().getId(), e.getAmount(), BigDecimal::add);
            List<ExpenseShare> shares = expenseShareRepository.findByExpenseId(e.getId());
            for (ExpenseShare s : shares) {
                owed.merge(s.getUser().getId(), s.getAmount(), BigDecimal::add);
            }
        }

        List<Map<String, Object>> balances = new ArrayList<>();
        for (TripMember m : members) {
            Long uid = m.getUser().getId();
            BigDecimal net = paid.getOrDefault(uid, BigDecimal.ZERO).subtract(owed.getOrDefault(uid, BigDecimal.ZERO));
            balances.add(Map.of(
                    "userId", uid,
                    "name", m.getUser().getName(),
                    "paid", paid.getOrDefault(uid, BigDecimal.ZERO),
                    "share", owed.getOrDefault(uid, BigDecimal.ZERO),
                    "net", net
            ));
        }

        return Map.of("total", total, "categoryTotals", categoryTotals, "balances", balances, "expenses", expenses);
    }
}
