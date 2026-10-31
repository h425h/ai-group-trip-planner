package com.example.demo.service;

import com.example.demo.model.*;
import com.example.demo.dto.CustomShareInput;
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
    public Expense addExpense(Long tripId, Long paidById, BigDecimal amount, String currency, String category, String description, List<Long> splitAmong) {
        return addExpense(tripId, paidById, amount, currency, category, description, splitAmong, null);
    }

    @Transactional
    public Expense addExpense(Long tripId, Long paidById, BigDecimal amount, String currency, String category,
                              String description, List<Long> splitAmong, List<CustomShareInput> customShares) {
        // An explicit custom split and the existing equal-split selector are mutually exclusive.
        if (customShares != null && (customShares.isEmpty() || splitAmong != null)) {
            throw new IllegalArgumentException("Provide custom shares or selected members, not both");
        }
        Trip trip = tripRepository.findById(tripId)
                .orElseThrow(() -> new IllegalArgumentException("Trip not found"));
        List<TripMember> members = tripMemberRepository.findByTripId(tripId);
        User paidBy = members.stream().map(TripMember::getUser)
                .filter(user -> user.getId().equals(paidById)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Payer must be a member of this trip"));
        Set<Long> memberIds = members.stream().map(member -> member.getUser().getId()).collect(Collectors.toSet());
        if (splitAmong != null && (splitAmong.isEmpty() || !memberIds.containsAll(splitAmong))) {
            throw new IllegalArgumentException("Choose at least one valid trip member to split the expense with");
        }
        Set<Long> splitIds = splitAmong == null ? memberIds : new HashSet<>(splitAmong);
        List<TripMember> splitMembers = members.stream().filter(member -> splitIds.contains(member.getUser().getId()))
                .sorted(Comparator.comparing(member -> member.getUser().getId())).toList();
        if (splitMembers.isEmpty()) throw new IllegalArgumentException("This trip has no members to split expenses with");
        if (category == null || category.isBlank()) throw new IllegalArgumentException("Choose an expense category");
        String cleanCategory = category.trim();
        if (isSettlement(cleanCategory)) {
            if (customShares != null) throw new IllegalArgumentException("Record repayments using a single recipient, not custom shares");
            cleanCategory = "SETTLEMENT";
            if (splitMembers.size() != 1 || splitMembers.getFirst().getUser().getId().equals(paidById)) {
                throw new IllegalArgumentException("A payment must have one recipient other than its payer");
            }
        }

        List<Expense> existing = expenseRepository.findByTripIdOrderByCreatedAtDesc(tripId);
        String ledgerCurrency = ledgerCurrency(existing, trip);
        String cleanCurrency = currency == null || currency.isBlank() ? ledgerCurrency : normalizeCurrency(currency);
        if (!existing.isEmpty() && !cleanCurrency.equals(ledgerCurrency)) {
            throw new IllegalArgumentException("This trip's expense ledger uses " + ledgerCurrency + ". Currency conversion is not supported.");
        }
        int minorDigits = Currency.getInstance(cleanCurrency).getDefaultFractionDigits();
        if (minorDigits < 0 || minorDigits > 2) throw new IllegalArgumentException("This currency is not supported by the expense ledger");
        if (amount == null || amount.signum() <= 0 || amount.compareTo(new BigDecimal("99999999.99")) > 0) {
            throw new IllegalArgumentException("Enter a positive expense amount up to 99,999,999.99");
        }
        try {
            amount = amount.setScale(minorDigits, RoundingMode.UNNECESSARY).setScale(2);
        } catch (ArithmeticException error) {
            throw new IllegalArgumentException("Amount must use at most " + minorDigits + " decimal places for " + cleanCurrency);
        }

        // Validate custom shares *before* saving the expense, so invalid input never creates a ledger entry.
        Map<Long, BigDecimal> validatedShares = null;
        if (customShares != null) {
            validatedShares = new LinkedHashMap<>();
            BigDecimal sum = BigDecimal.ZERO;
            for (CustomShareInput share : customShares) {
                if (share == null || share.userId() == null || !memberIds.contains(share.userId())) {
                    throw new IllegalArgumentException("Custom shares must reference trip members");
                }
                if (validatedShares.containsKey(share.userId())) {
                    throw new IllegalArgumentException("The same member cannot appear twice in custom shares");
                }
                if (share.amount() == null || share.amount().signum() <= 0) {
                    throw new IllegalArgumentException("Custom share amounts must be positive");
                }
                BigDecimal normalized;
                try {
                    normalized = share.amount().setScale(minorDigits, RoundingMode.UNNECESSARY).setScale(2);
                } catch (ArithmeticException error) {
                    throw new IllegalArgumentException("Custom shares must use at most " + minorDigits + " decimal places for " + cleanCurrency);
                }
                validatedShares.put(share.userId(), normalized);
                sum = sum.add(normalized);
            }
            if (sum.compareTo(amount) != 0) {
                throw new IllegalArgumentException("Custom shares must add up exactly to the expense amount");
            }
        }

        Expense expense = expenseRepository.save(Expense.builder()
                .trip(trip).paidBy(paidBy).amount(amount).currency(cleanCurrency)
                .category(cleanCategory).description(description).build());

        if (validatedShares != null) {
            Map<Long, BigDecimal> sharesByUserId = validatedShares;
            members.stream().filter(member -> sharesByUserId.containsKey(member.getUser().getId()))
                    .sorted(Comparator.comparing(member -> member.getUser().getId()))
                    .forEach(member -> expenseShareRepository.save(ExpenseShare.builder()
                            .expense(expense).user(member.getUser())
                            .amount(sharesByUserId.get(member.getUser().getId())).settled(false).build()));
            return expense;
        }

        // Allocate indivisible minor units in stable member order; the shares always sum to the expense.
        long units = amount.movePointRight(minorDigits).longValueExact();
        long baseUnits = units / splitMembers.size();
        long extraUnits = units % splitMembers.size();
        for (int index = 0; index < splitMembers.size(); index++) {
            TripMember m = splitMembers.get(index);
            BigDecimal share = BigDecimal.valueOf(baseUnits + (index < extraUnits ? 1 : 0), minorDigits).setScale(2);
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
        Trip trip = tripRepository.findById(tripId).orElseThrow(() -> new IllegalArgumentException("Trip not found"));
        String currency = ledgerCurrency(expenses, trip);

        List<Expense> spending = expenses.stream().filter(expense -> !isSettlement(expense.getCategory())).toList();
        BigDecimal total = spending.stream().map(Expense::getAmount).reduce(BigDecimal.ZERO, BigDecimal::add);

        Map<String, BigDecimal> categoryTotals = spending.stream()
                .collect(Collectors.groupingBy(expense -> expense.getCategory() == null ? "Other" : expense.getCategory(),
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

        return Map.of("total", total, "categoryTotals", categoryTotals, "balances", balances, "expenses", expenses, "currency", currency);
    }

    private static boolean isSettlement(String category) {
        return category != null && "SETTLEMENT".equalsIgnoreCase(category.trim());
    }

    private static String normalizeCurrency(String currency) {
        try {
            return Currency.getInstance(currency.trim().toUpperCase(Locale.ROOT)).getCurrencyCode();
        } catch (IllegalArgumentException error) {
            throw new IllegalArgumentException("Choose a valid currency code, such as AUD or USD");
        }
    }

    private static String ledgerCurrency(List<Expense> expenses, Trip trip) {
        if (!expenses.isEmpty()) return normalizeCurrency(expenses.getFirst().getCurrency() == null ? "AUD" : expenses.getFirst().getCurrency());
        String budget = trip.getBudget() == null ? "" : trip.getBudget().stripLeading();
        if (budget.startsWith("A$")) return "AUD";
        if (budget.startsWith("NZ$")) return "NZD";
        if (budget.startsWith("C$")) return "CAD";
        if (budget.startsWith("S$")) return "SGD";
        if (budget.startsWith("$")) return "USD";
        if (budget.startsWith("€")) return "EUR";
        if (budget.startsWith("£")) return "GBP";
        if (budget.startsWith("¥")) return "JPY";
        if (budget.startsWith("฿")) return "THB";
        if (budget.startsWith("Rp")) return "IDR";
        return "AUD";
    }
}
