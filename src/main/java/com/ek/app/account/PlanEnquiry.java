package com.ek.app.account;

import java.time.Instant;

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

/** A seller asking to talk to us: either about an Enterprise plan, or to be switched on to PRO (until online payment exists). */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "plan_enquiry", indexes = @Index(name = "idx_plan_enquiry_account", columnList = "account_id"))
public class PlanEnquiry {
    public static final String ENTERPRISE = "ENTERPRISE";
    public static final String UPGRADE = "UPGRADE";
    /** Asking us to set up order and label automation at their packing desk. */
    public static final String AUTOMATION = "AUTOMATION";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "account_id", nullable = false)
    private Long accountId;

    /** ENTERPRISE, UPGRADE or AUTOMATION. */
    @Column(nullable = false, length = 20)
    private String kind;

    @Column(length = 255)
    private String company;

    @Column(name = "team_size", length = 40)
    private String teamSize;

    @Column(length = 30)
    private String phone;

    @Column(length = 2000)
    private String message;

    /** NEW until staff marks it DONE. */
    @Column(nullable = false, length = 10)
    private String status = "NEW";

    @Column(name = "created_at", nullable = false)
    private Instant createdAt = Instant.now();
}
