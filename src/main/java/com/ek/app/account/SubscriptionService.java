package com.ek.app.account;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Set;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import lombok.RequiredArgsConstructor;

/**
 * Plans: a 15 day free trial, PRO at 1,999 rupees a month (plus GST), ENTERPRISE by agreement, and STAFF for our own login.
 * The profit calculator is free for every account, forever. A plan only decides whether order and label automation can be
 * changed or run: when the trial or a paid period ends that part turns read-only (see {@link SubscriptionGuard}).
 * Nothing is ever deleted because a plan ended.
 */
@Service
@RequiredArgsConstructor
public class SubscriptionService {

    public static final String TRIAL = "TRIAL";
    public static final String PRO = "PRO";
    public static final String ENTERPRISE = "ENTERPRISE";
    public static final String STAFF = "STAFF";
    public static final Set<String> PLANS = Set.of(TRIAL, PRO, ENTERPRISE, STAFF);

    public static final int TRIAL_DAYS = 15;
    /** What PRO costs a month, before GST. */
    public static final int PRO_PRICE_RUPEES = 1999;
    public static final int GST_PERCENT = 18;

    public static final String TRIALING = "TRIALING";
    public static final String ACTIVE = "ACTIVE";
    public static final String EXPIRED = "EXPIRED";

    /** What the page needs to show: who is on what, until when, and whether changes are allowed right now. */
    public record View(String plan, String status, boolean entitled, Instant trialEndsAt, Instant paidUntil, Integer daysLeft,
            int proPriceRupees, int gstPercent, int trialDays) {
    }

    private final AccountRepository repo;

    /** The state of an account at a moment. A row with no plan yet is treated like a trial that started when it was created. */
    public static View view(Account a, Instant now) {
        boolean staff = Account.ROLE_ADMIN.equals(a.getRole()) || STAFF.equals(a.getPlan());
        String plan = staff ? STAFF : a.getPlan() == null ? TRIAL : a.getPlan();
        Instant trialEnd = a.getTrialEndsAt() != null ? a.getTrialEndsAt()
                : a.getCreatedAt() == null ? null : a.getCreatedAt().plus(TRIAL_DAYS, java.time.temporal.ChronoUnit.DAYS);
        String status;
        Instant until = null;
        switch (plan) {
            case STAFF -> status = ACTIVE;
            case PRO -> {
                until = a.getPaidUntil();
                status = until != null && now.isBefore(until) ? ACTIVE : EXPIRED;
            }
            case ENTERPRISE -> {
                until = a.getPaidUntil();
                status = until == null || now.isBefore(until) ? ACTIVE : EXPIRED;
            }
            default -> {
                until = trialEnd;
                status = until != null && now.isBefore(until) ? TRIALING : EXPIRED;
            }
        }
        Integer daysLeft = null;
        if (until != null && !EXPIRED.equals(status)) {
            daysLeft = (int) Math.max(1, (Duration.between(now, until).toHours() + 23) / 24);
        }
        return new View(plan, status, !EXPIRED.equals(status), TRIAL.equals(plan) ? trialEnd : a.getTrialEndsAt(), a.getPaidUntil(),
                daysLeft, PRO_PRICE_RUPEES, GST_PERCENT, TRIAL_DAYS);
    }

    public View view(Account a) {
        return view(a, Instant.now());
    }

    /** Called before anything is changed. Throws 402 with a plain sentence when the plan has ended. */
    public void requireEntitled(Account a) {
        View v = view(a);
        if (!v.entitled()) {
            String what = TRIAL.equals(v.plan()) ? "Your free trial of order and label automation has ended." : "Your plan has ended.";
            throw new ResponseStatusException(HttpStatus.PAYMENT_REQUIRED,
                    what + " Your profit reports stay free. Choose Pro to switch order and label automation back on.");
        }
    }

    /** Staff sets an account's plan by hand (for example after a payment arrives). A paid plan needs an end date. */
    @Transactional
    public Account setPlan(Long accountId, String plan, Instant paidUntil, Instant trialEndsAt) {
        String p = plan == null ? "" : plan.trim().toUpperCase(java.util.Locale.ROOT);
        if (!PLANS.contains(p)) throw new IllegalArgumentException("Plan must be one of " + List.of(TRIAL, PRO, ENTERPRISE, STAFF));
        if (PRO.equals(p) && paidUntil == null) throw new IllegalArgumentException("A PRO plan needs paidUntil, the date it is paid up to");
        Account a = repo.findById(accountId).orElseThrow(() -> new IllegalArgumentException("Account not found"));
        if (Account.ROLE_ADMIN.equals(a.getRole()) && !STAFF.equals(p)) throw new IllegalArgumentException("A staff login stays on the STAFF plan");
        a.setPlan(p);
        a.setPaidUntil(PRO.equals(p) || ENTERPRISE.equals(p) ? paidUntil : null);
        if (trialEndsAt != null) a.setTrialEndsAt(trialEndsAt);
        return repo.save(a);
    }
}
