package com.ek.app.pnl.db;

import java.math.BigDecimal;
import java.time.LocalDate;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Cost of one EarendelKids SKU from a date onwards. A month uses the latest row whose
 * effective_from is on or before the month's last day, so later price changes never
 * rewrite older months.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "pnl_item_cost",
        uniqueConstraints = @UniqueConstraint(name = "uq_pnl_item_cost_acct", columnNames = { "account_id", "item_sku", "effective_from" }))
public class ItemCost {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** The seller who owns this row (accounts.id). */
    @Column(name = "account_id")
    private Long accountId;

    @Column(name = "item_sku", length = 64, nullable = false)
    private String itemSku;

    @Column(name = "item_name", length = 255)
    private String itemName;

    /** Landed purchase cost per unit, EXCLUDING GST (the GST paid is claimed as input credit). */
    @Column(name = "cost_price", precision = 12, scale = 2, nullable = false)
    private BigDecimal costPrice;

    /** GST % you charge customers on this product (output GST), e.g. 12 or 18. */
    @Column(name = "sale_gst_rate", precision = 5, scale = 2)
    private BigDecimal saleGstRate;

    @Column(name = "effective_from", nullable = false)
    private LocalDate effectiveFrom;
}
