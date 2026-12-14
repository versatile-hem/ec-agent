package com.ek.app.pnl.db;

import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * PER_UNIT       cost for every unit dispatched (packaging, tape, label roll...), amount per unit
 * FIXED_MONTHLY  total for the month (rent, salary, CA, tools, electricity...),
 *                shared across that month's net-sold units of all channels
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "pnl_expense", indexes = @Index(name = "idx_pnl_expense_acct_month", columnList = "account_id, month"))
public class PnlExpense {

    public enum Kind { PER_UNIT, FIXED_MONTHLY }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** The seller who owns this row (accounts.id). */
    @Column(name = "account_id")
    private Long accountId;

    @Column(name = "month", length = 7, nullable = false)
    private String month;

    @Enumerated(EnumType.STRING)
    @Column(name = "kind", length = 16, nullable = false)
    private Kind kind;

    @Column(name = "category", length = 64, nullable = false)
    private String category;

    /** Amount excluding GST. */
    @Column(name = "amount", precision = 14, scale = 2, nullable = false)
    private BigDecimal amount;

    @Column(name = "note", length = 255)
    private String note;
}
