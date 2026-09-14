package com.example.demo.repository;

import com.example.demo.model.ExpenseShare;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;

public interface ExpenseShareRepository extends JpaRepository<ExpenseShare, Long> {
    List<ExpenseShare> findByExpenseId(Long expenseId);
    List<ExpenseShare> findByUserId(Long userId);
    void deleteByExpenseId(Long expenseId);
    void deleteByUserId(Long userId);
}
