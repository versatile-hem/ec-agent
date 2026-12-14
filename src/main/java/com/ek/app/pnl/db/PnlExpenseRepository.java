package com.ek.app.pnl.db;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PnlExpenseRepository extends JpaRepository<PnlExpense, Long> {
    List<PnlExpense> findByMonthOrderByKindAscCategoryAsc(String month);
}
