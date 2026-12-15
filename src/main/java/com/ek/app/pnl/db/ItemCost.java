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

    /**
     * Landed cost of one sale unit: buying price before GST, plus any purchase GST you cannot claim, plus packing.
     * When the three parts below are stored, this is always their sum.
     */
    @Column(name = "cost_price", precision = 12, scale = 2, nullable = false)
    private BigDecimal costPrice;

    /** Buying price of one sale unit before GST (a pack of 12 is the price of the whole pack). Null for rows saved without a breakdown. */
    @Column(name = "purchase_price", precision = 12, scale = 2)
    private BigDecimal purchasePrice;

    /** Purchase GST you cannot claim back, per sale unit. Zero when you claim it all. Null when no breakdown was saved. */
    @Column(name = "purchase_gst", precision = 12, scale = 2)
    private BigDecimal purchaseGst;

    /** Packing material per sale unit. Null when no breakdown was saved. */
    @Column(name = "packing_cost", precision = 12, scale = 2)
    private BigDecimal packingCost;

    /** GST % you charge customers on this product (output GST), e.g. 12 or 18. */
    @Column(name = "sale_gst_rate", precision = 5, scale = 2)
    private BigDecimal saleGstRate;

    @Column(name = "effective_from", nullable = false)
    private LocalDate effectiveFrom;
}
