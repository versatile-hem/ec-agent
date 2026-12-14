package com.ek.app.pnl.db;

import java.util.List;
import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface PnlExpenseRepository extends JpaRepository<PnlExpense, Long> {

    List<PnlExpense> findByAccountIdAndMonthOrderByKindAscCategoryAsc(Long accountId, String month);

    Optional<PnlExpense> findByIdAndAccountId(Long id, Long accountId);
}
