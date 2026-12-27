package com.ek.app.pnl.db;

import java.math.BigDecimal;
import java.time.Instant;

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

/** One uploaded monthly report. Re-uploading the same channel + type + month replaces it. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "pnl_upload",
        uniqueConstraints = @UniqueConstraint(name = "uq_pnl_upload_acct", columnNames = { "account_id", "channel", "report_type", "month" }))
public class PnlUpload {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** The seller who owns this row (accounts.id). */
    @Column(name = "account_id")
    private Long accountId;

    @Column(name = "channel", length = 32, nullable = false)
    private String channel;            // FLIPKART, MEESHO

    @Column(name = "report_type", length = 32, nullable = false)
    private String reportType;         // SALES, ADS, CATALOG_PROFIT

    @Column(name = "month", length = 7, nullable = false)
    private String month;              // 2026-11

    @Column(name = "file_name", length = 255)
    private String fileName;

    @Column(name = "detected_period", length = 64)
    private String detectedPeriod;

    /** Flipkart P&L only: the month's ad cost (ex GST) from the report's Overall Summary. Null for other files. */
    @Column(name = "summary_ads", precision = 14, scale = 2)
    private BigDecimal summaryAds;

    /** Flipkart P&L only: the month's Input Tax Credits (GST + TCS + TDS) from the report's Overall Summary. */
    @Column(name = "summary_credits", precision = 14, scale = 2)
    private BigDecimal summaryCredits;

    @Column(name = "row_count", nullable = false)
    private int rowCount;

    @Column(name = "uploaded_at", nullable = false)
    private Instant uploadedAt = Instant.now();
}
