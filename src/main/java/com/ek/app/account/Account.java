package com.ek.app.account;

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

/** One seller (or the admin). Every row of seller data points here through account_id. */
@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "accounts", uniqueConstraints = @UniqueConstraint(name = "uq_account_email", columnNames = "email"))
public class Account {

    public static final String ROLE_SELLER = "SELLER";
    public static final String ROLE_ADMIN = "ADMIN";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** Lower-case login email. */
    @Column(nullable = false, length = 255)
    private String email;

    /** Google's stable user id ("sub"); empty for the built-in admin. */
    @Column(name = "google_sub", length = 64)
    private String googleSub;

    @Column(length = 255)
    private String name;

    @Column(name = "picture_url", length = 1000)
    private String pictureUrl;

    @Column(name = "business_name", length = 255)
    private String businessName;

    @Column(length = 20)
    private String gstin;

    @Column(length = 30)
    private String phone;

    @Column(nullable = false, length = 20)
    private String role;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "last_login_at")
    private Instant lastLoginAt;

    /** TRIAL, PRO, ENTERPRISE or STAFF. Null only on rows from before plans existed; the start-up migration fills it. */
    @Column(length = 20)
    private String plan;

    /** Last moment of the free trial. */
    @Column(name = "trial_ends_at")
    private Instant trialEndsAt;

    /** Last moment the paid plan is covered. Null on ENTERPRISE means an open-ended contract. */
    @Column(name = "paid_until")
    private Instant paidUntil;
}
