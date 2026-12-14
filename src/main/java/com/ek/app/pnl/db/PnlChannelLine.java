package com.ek.app.pnl.db;

import java.math.BigDecimal;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One channel SKU (or Meesho catalog) from one uploaded report, as numbers ready for the P&L. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "pnl_channel_line", indexes = {
        @Index(name = "idx_pnl_line_acct_month", columnList = "account_id, month, channel"),
        @Index(name = "idx_pnl_line_upload", columnList = "upload_id") })
public class PnlChannelLine {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** The seller who owns this row (accounts.id). */
    @Column(name = "account_id")
    private Long accountId;

    @Column(name = "upload_id", nullable = false)
    private Long uploadId;

    @Column(name = "month", length = 7, nullable = false)
    private String month;

    @Column(name = "channel", length = 32, nullable = false)
    private String channel;

    @Column(name = "report_type", length = 32, nullable = false)
    private String reportType;

    @Column(name = "channel_sku", length = 128, nullable = false)
    private String channelSku;

    @Column(name = "title", length = 512)
    private String title;

    private int grossUnits;
    private int cancelledUnits;
    private int rtoUnits;
    private int customerReturnUnits;
    private int dispatchedUnits;
    private int netUnits;

    @Column(precision = 14, scale = 4) private BigDecimal salesAmount = BigDecimal.ZERO;
    @Column(precision = 14, scale = 4) private BigDecimal marketplaceFees = BigDecimal.ZERO;
    @Column(precision = 14, scale = 4) private BigDecimal settlementAmount = BigDecimal.ZERO;
    @Column(precision = 14, scale = 4) private BigDecimal taxCredits = BigDecimal.ZERO;
    @Column(precision = 14, scale = 4) private BigDecimal pendingAmount = BigDecimal.ZERO;
    @Column(precision = 14, scale = 4) private BigDecimal adsAmount = BigDecimal.ZERO;

    private boolean adsIncludesGst;

    /** Sale GST % of the mapped product(s). Filled by PnlReportService.refreshGst; null until then. */
    @Column(name = "gst_rate", precision = 7, scale = 2)
    private BigDecimal gstRate;

    /** GST inside the sales amount = sales x rate / (100 + rate). Filled by PnlReportService.refreshGst. */
    @Column(name = "gst_amount", precision = 14, scale = 4)
    private BigDecimal gstAmount;
}
