package com.example.demo.service;

import com.example.demo.dto.CustomShareInput;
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

    @Transactional
    public Expense addExpense(Long tripId, Long callerUserId, Long paidById, BigDecimal amount, String currency,
                              String category, String description, List<Long> splitAmong,
                              List<CustomShareInput> customShares) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException("Amount must be positive");
        }
        if (category == null || category.isBlank()) {
            throw new IllegalArgumentException("Category is required");
        }
        if (splitAmong != null && !splitAmong.isEmpty() && customShares != null && !customShares.isEmpty()) {
            throw new IllegalArgumentException("Cannot specify both splitAmong and customShares");
        }

        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new IllegalArgumentException("Trip not found"));

        TripMember callerMember = tripMemberRepository.findByTripIdAndUserId(tripId, callerUserId)
                .orElseThrow(() -> new IllegalStateException("Not a member of this trip"));
        if ("VIEWER".equals(callerMember.getRole())) {
            throw new IllegalStateException("Viewers cannot add expenses");
        }

        tripMemberRepository.findByTripIdAndUserId(tripId, paidById)
                .orElseThrow(() -> new IllegalArgumentException("Paid-by user is not a member of this trip"));

        String effectiveCurrency = currency != null && !currency.isBlank() ? currency.toUpperCase() : trip.getEffectiveCurrency();
        if (!effectiveCurrency.equals(trip.getEffectiveCurrency())) {
            throw new IllegalArgumentException("Currency mismatch: expense is " + effectiveCurrency + " but trip uses " + trip.getEffectiveCurrency());
        }

        User paidBy = userRepository.findById(paidById)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));

        Expense expense = Expense.builder()
                .trip(trip).paidBy(paidBy).amount(amount)
                .currency(effectiveCurrency)
                .category(category).description(description)
                .build();
        expense = expenseRepository.save(expense);

        if (customShares != null && !customShares.isEmpty()) {
            validateCustomShares(customShares, amount, tripId);
            for (CustomShareInput entry : customShares) {
                User shareUser = userRepository.findById(entry.userId())
                        .orElseThrow(() -> new IllegalArgumentException("User not found: " + entry.userId()));
                expenseShareRepository.save(ExpenseShare.builder()
                        .expense(expense).user(shareUser)
                        .amount(entry.amount()).settled(false)
                        .build());
            }
        } else {
            List<TripMember> members = tripMemberRepository.findByTripId(tripId);
            List<TripMember> splitMembers;
            if (splitAmong != null && !splitAmong.isEmpty()) {
                Set<Long> splitSet = new HashSet<>(splitAmong);
                for (Long uid : splitAmong) {
                    if (members.stream().noneMatch(m -> m.getUser().getId().equals(uid))) {
                        throw new IllegalArgumentException("User " + uid + " is not a member of this trip");
                    }
                }
                splitMembers = members.stream()
                        .filter(m -> splitSet.contains(m.getUser().getId()))
                        .toList();
            } else {
                splitMembers = members;
            }

            BigDecimal share = amount.divide(BigDecimal.valueOf(splitMembers.size()), 2, RoundingMode.DOWN);
            BigDecimal distributed = share.multiply(BigDecimal.valueOf(splitMembers.size()));
            BigDecimal remainder = amount.subtract(distributed);

            for (int i = 0; i < splitMembers.size(); i++) {
                BigDecimal memberShare = (i == 0) ? share.add(remainder) : share;
                expenseShareRepository.save(ExpenseShare.builder()
                        .expense(expense).user(splitMembers.get(i).getUser())
                        .amount(memberShare).settled(false)
                        .build());
            }
        }
        return expense;
    }

    private void validateCustomShares(List<CustomShareInput> customShares, BigDecimal amount, Long tripId) {
        Set<Long> seen = new HashSet<>();
        for (CustomShareInput entry : customShares) {
            if (entry.userId() == null) {
                throw new IllegalArgumentException("Custom share userId cannot be null");
            }
            if (!seen.add(entry.userId())) {
                throw new IllegalArgumentException("Duplicate userId in custom shares: " + entry.userId());
            }
            if (entry.amount() == null || entry.amount().compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException("Custom share amount must be positive");
            }
            if (entry.amount().scale() > 2) {
                throw new IllegalArgumentException("Custom share amount cannot have more than 2 decimal places");
            }
            tripMemberRepository.findByTripIdAndUserId(tripId, entry.userId())
                    .orElseThrow(() -> new IllegalArgumentException("User " + entry.userId() + " is not a member of this trip"));
        }
        BigDecimal sharesTotal = customShares.stream()
                .map(CustomShareInput::amount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        if (sharesTotal.compareTo(amount) != 0) {
            throw new IllegalArgumentException("Custom shares must sum to the expense amount");
        }
    }

    @Transactional
    public void deleteExpense(Long expenseId, Long userId) {
        Expense expense = expenseRepository.findById(expenseId)
                .orElseThrow(() -> new IllegalArgumentException("Expense not found"));
        tripMemberRepository.findByTripIdAndUserId(expense.getTrip().getId(), userId)
                .orElseThrow(() -> new IllegalStateException("Not a member of this trip"));
        expenseShareRepository.deleteByExpenseId(expenseId);
        expenseRepository.deleteById(expenseId);
    }

    @Transactional
    public void settleShare(Long shareId, Long userId) {
        ExpenseShare share = expenseShareRepository.findById(shareId)
                .orElseThrow(() -> new IllegalArgumentException("Share not found"));
        tripMemberRepository.findByTripIdAndUserId(share.getExpense().getTrip().getId(), userId)
                .orElseThrow(() -> new IllegalStateException("Not a member of this trip"));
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
