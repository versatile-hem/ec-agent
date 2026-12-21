package com.ek.app.autolabel;

import java.time.Instant;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/** One Flipkart shipment (or a test label) going through pack, label, print and dispatch for one seller. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "label_job",
        uniqueConstraints = @UniqueConstraint(name = "uq_label_job_shipment", columnNames = { "account_id", "shipment_id" }),
        indexes = @Index(name = "idx_label_job_account_status", columnList = "account_id,status"))
public class LabelJob {

    public static final String KIND_SHIPMENT = "SHIPMENT";
    public static final String KIND_TEST = "TEST";

    // statuses
    public static final String WOULD_PACK = "WOULD_PACK";     // test mode: would be packed and printed
    public static final String NEEDS_INFO = "NEEDS_INFO";     // box size or GST missing
    public static final String HELD = "HELD";                 // on hold at Flipkart, or the seller packs it by hand
    public static final String LABEL_READY = "LABEL_READY";   // packed, label stored, waiting to be printed
    public static final String PRINTING = "PRINTING";         // handed to the print app
    public static final String PRINTED = "PRINTED";
    public static final String DISPATCHED = "DISPATCHED";     // marked ready to dispatch at Flipkart
    public static final String FAILED = "FAILED";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @Column(name = "account_id", nullable = false)
    private Long accountId;
    @Column(nullable = false, length = 12)
    private String kind = KIND_SHIPMENT;
    /** Null for a test label (a unique key with a null never clashes). */
    @Column(name = "shipment_id", length = 80)
    private String shipmentId;
    @Column(name = "order_ref", length = 120)
    private String orderRef;
    @Column(length = 400)
    private String sku;
    private Integer qty;
    @Column(name = "dispatch_by", length = 40)
    private String dispatchBy;
    @Column(name = "location_id", length = 120)
    private String locationId;
    @Column(nullable = false, length = 14)
    private String status;
    @Column(length = 500)
    private String message;
    /** True once the label may go to the print app: at once in full-auto mode, on "Print" in assisted mode. */
    /** True once Tamqor itself packed this shipment, so a later run may fetch its label. Shipments the seller packed by hand are never touched. */
    @Column(name = "packed_by_us", nullable = false)
    private boolean packedByUs;
    @Column(name = "print_requested", nullable = false)
    private boolean printRequested;
    @Column(name = "print_attempts", nullable = false)
    private int printAttempts;
    @Column(name = "claimed_at")
    private Instant claimedAt;
    @JdbcTypeCode(SqlTypes.VARBINARY)
    @Column(name = "pdf", length = 1_000_000)
    private byte[] pdf;
    @Column(name = "created_at", nullable = false)
    private Instant createdAt;
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;
    @Column(name = "printed_at")
    private Instant printedAt;
    @Column(name = "dispatched_at")
    private Instant dispatchedAt;
}
