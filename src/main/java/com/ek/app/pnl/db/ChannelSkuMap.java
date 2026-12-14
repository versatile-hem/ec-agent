package com.ek.app.pnl.db;

import java.math.BigDecimal;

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
 * Channel SKU -> EarendelKids SKU. One row per product inside the listing:
 *   single listing  : 1 row,  qty 1
 *   pack of 2       : 1 row,  qty 2
 *   combo (A + B)   : 2 rows, qty 1 each
 * For Meesho the channel SKU is the Catalog ID.
 */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "pnl_channel_sku_map",
        uniqueConstraints = @UniqueConstraint(name = "uq_pnl_sku_map_acct", columnNames = { "account_id", "channel", "channel_sku", "item_sku" }))
public class ChannelSkuMap {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** The seller who owns this row (accounts.id). */
    @Column(name = "account_id")
    private Long accountId;

    @Column(name = "channel", length = 32, nullable = false)
    private String channel;

    @Column(name = "channel_sku", length = 128, nullable = false)
    private String channelSku;

    @Column(name = "item_sku", length = 64, nullable = false)
    private String itemSku;            // EarendelKids SKU (same as product.sku)

    @Column(name = "qty", precision = 10, scale = 3, nullable = false)
    private BigDecimal qty = BigDecimal.ONE;
}
