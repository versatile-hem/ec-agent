package com.ek.app.autolabel;

import java.math.BigDecimal;
import java.time.Instant;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One seller's Flipkart auto-label setup: store connection, box and GST defaults, printer and the rules it runs by. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "label_settings", uniqueConstraints = @UniqueConstraint(name = "uq_label_settings_account", columnNames = "account_id"))
public class LabelSettings {

    public static final String TEST = "TEST";
    public static final String ASSISTED = "ASSISTED";
    public static final String FULL = "FULL";
    public static final String DISPATCH_AFTER_PRINT = "PRINT";
    public static final String DISPATCH_MANUAL = "MANUAL";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "account_id", nullable = false)
    private Long accountId;

    // ---- 1. Flipkart connection. The secret is stored encrypted and never sent back to the browser.
    @Column(name = "flipkart_app_id", length = 120)
    private String flipkartAppId;
    @Column(name = "flipkart_app_secret_enc", length = 600)
    private String flipkartAppSecretEnc;
    @Column(name = "flipkart_connected", nullable = false)
    private boolean flipkartConnected;
    @Column(name = "location_id", length = 120)
    private String locationId;
    @Column(name = "location_name", length = 255)
    private String locationName;

    // ---- 2. Box size and GST defaults (a product row overrides them)
    @Column(name = "def_length", precision = 10, scale = 2)
    private BigDecimal defLength;
    @Column(name = "def_breadth", precision = 10, scale = 2)
    private BigDecimal defBreadth;
    @Column(name = "def_height", precision = 10, scale = 2)
    private BigDecimal defHeight;
    @Column(name = "def_weight_kg", precision = 10, scale = 3)
    private BigDecimal defWeightKg;
    @Column(name = "def_gst", precision = 5, scale = 2)
    private BigDecimal defGst;

    // ---- 3. Printer (the print app on the seller's computer does the printing)
    @Column(name = "printer_name", length = 255)
    private String printerName;
    @Column(name = "label_width_mm", nullable = false)
    private int labelWidthMm = 100;
    @Column(name = "label_height_mm", nullable = false)
    private int labelHeightMm = 150;
    @Column(name = "test_print_ok", nullable = false)
    private boolean testPrintOk;

    // ---- 4. Mode and rules
    @Column(nullable = false, length = 12)
    private String mode = TEST;
    @Column(nullable = false)
    private boolean enabled;
    @Column(nullable = false)
    private boolean paused;
    @Column(name = "interval_minutes", nullable = false)
    private int intervalMinutes = 5;
    @Column(name = "gap_seconds", nullable = false)
    private int gapSeconds;
    @Column(name = "batch_size", nullable = false)
    private int batchSize = 10;
    @Column(name = "all_day", nullable = false)
    private boolean allDay = false;
    @Column(name = "window_start", length = 5)
    private String windowStart = "09:00";
    @Column(name = "window_end", length = 5)
    private String windowEnd = "19:00";
    @Column(name = "stop_after_orders")
    private Integer stopAfterOrders;
    @Column(name = "dispatch_when", nullable = false, length = 10)
    private String dispatchWhen = DISPATCH_AFTER_PRINT;
    @Column(name = "alert_email", length = 255)
    private String alertEmail;
    @Column(name = "daily_summary", nullable = false)
    private boolean dailySummary;
    @Column(name = "last_summary_on", length = 10)
    private String lastSummaryOn;

    // ---- bookkeeping
    /** Goes up on every save, so the print app can tell its settings are out of date. */
    @Column(name = "config_version", nullable = false)
    private long configVersion = 1;
    @Column(name = "test_started_at")
    private Instant testStartedAt;
    @Column(name = "next_run_at")
    private Instant nextRunAt;
    @Column(name = "last_run_at")
    private Instant lastRunAt;
    @Column(name = "last_run_message", length = 500)
    private String lastRunMessage;
    @Column(name = "updated_at")
    private Instant updatedAt;

    public boolean hasBoxDefault() {
        return defLength != null && defBreadth != null && defHeight != null && defWeightKg != null;
    }
}
