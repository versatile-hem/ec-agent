package com.ek.app.autolabel;

import java.math.BigDecimal;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** Box size and GST for one Flipkart SKU of one seller. Any empty field falls back to the seller's default. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "label_product", uniqueConstraints = @UniqueConstraint(name = "uq_label_product", columnNames = { "account_id", "sku" }))
public class LabelProduct {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "account_id", nullable = false)
    private Long accountId;
    @Column(nullable = false, length = 200)
    private String sku;
    @Column(precision = 10, scale = 2)
    private BigDecimal length;
    @Column(precision = 10, scale = 2)
    private BigDecimal breadth;
    @Column(precision = 10, scale = 2)
    private BigDecimal height;
    @Column(name = "weight_kg", precision = 10, scale = 3)
    private BigDecimal weightKg;
    @Column(precision = 5, scale = 2)
    private BigDecimal gst;
    /** Orders of this product are never packed by Tamqor: the seller packs them by hand. */
    @Column(nullable = false)
    private boolean hold;
}
