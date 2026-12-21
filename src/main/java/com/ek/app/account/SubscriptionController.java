package com.ek.app.account;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import lombok.RequiredArgsConstructor;

/** The seller's own plan and "talk to us" requests, and the staff tools to see them and switch a plan on by hand. */
@RestController
@RequiredArgsConstructor
public class SubscriptionController {

    public record EnquiryRequest(String kind, String company, String teamSize, String phone, String message) {
    }

    public record AccountRow(Long id, String email, String name, String businessName, String role, Instant createdAt,
            Instant lastLoginAt, SubscriptionService.View subscription) {
    }

    public record PlanChange(String plan, Instant paidUntil, Instant trialEndsAt) {
    }

    public record EnquiryRow(Long id, Long accountId, String email, String name, String kind, String company, String teamSize,
            String phone, String message, String status, Instant createdAt) {
    }

    private static final int MAX_ENQUIRIES_PER_DAY = 3;

    private final CurrentAccount current;
    private final SubscriptionService subscriptions;
    private final AccountRepository accountRepo;
    private final PlanEnquiryRepository enquiryRepo;

    // ------------------------------------------------------------------ the seller

    @GetMapping("/api/account/subscription")
    public SubscriptionService.View mine() {
        return subscriptions.view(current.get());
    }

    @PostMapping("/api/account/enquiries")
    public ResponseEntity<Map<String, String>> enquire(@RequestBody EnquiryRequest b) {
        Account a = current.get();
        String kind = b.kind() == null ? "" : b.kind().trim().toUpperCase(java.util.Locale.ROOT);
        if (!PlanEnquiry.ENTERPRISE.equals(kind) && !PlanEnquiry.UPGRADE.equals(kind) && !PlanEnquiry.AUTOMATION.equals(kind)) {
            throw new IllegalArgumentException("kind must be ENTERPRISE, UPGRADE or AUTOMATION");
        }
        String phone = trim(b.phone(), 30);
        if (phone == null) throw new IllegalArgumentException("Please give a phone number we can reach you on");
        if (accountRepoCountToday(a.getId()) >= MAX_ENQUIRIES_PER_DAY) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "You have already sent a few requests today. We will get back to you soon.");
        }
        PlanEnquiry e = new PlanEnquiry();
        e.setAccountId(a.getId());
        e.setKind(kind);
        e.setCompany(trim(b.company(), 255));
        e.setTeamSize(trim(b.teamSize(), 40));
        e.setPhone(phone);
        e.setMessage(trim(b.message(), 2000));
        enquiryRepo.save(e);
        return ResponseEntity.status(HttpStatus.CREATED).body(Map.of("status", "received"));
    }

    private long accountRepoCountToday(Long accountId) {
        return enquiryRepo.countByAccountIdAndCreatedAtAfter(accountId, Instant.now().minus(Duration.ofDays(1)));
    }

    private static String trim(String v, int max) {
        if (v == null) return null;
        String t = v.trim();
        if (t.isEmpty()) return null;
        return t.length() > max ? t.substring(0, max) : t;
    }

    // ------------------------------------------------------------------ staff (the default rule for /api/** is ADMIN only)

    @GetMapping("/api/admin/accounts")
    public List<AccountRow> accounts() {
        Instant now = Instant.now();
        return accountRepo.findAll().stream()
                .map(a -> new AccountRow(a.getId(), a.getEmail(), a.getName(), a.getBusinessName(), a.getRole(), a.getCreatedAt(),
                        a.getLastLoginAt(), SubscriptionService.view(a, now)))
                .sorted((x, y) -> y.createdAt().compareTo(x.createdAt()))
                .toList();
    }

    /** Body: {"plan":"PRO","paidUntil":"2027-01-15T18:29:59Z"}. */
    @PutMapping("/api/admin/accounts/{id}/subscription")
    public SubscriptionService.View setPlan(@PathVariable Long id, @RequestBody PlanChange b) {
        return SubscriptionService.view(subscriptions.setPlan(id, b.plan(), b.paidUntil(), b.trialEndsAt()), Instant.now());
    }

    @GetMapping("/api/admin/enquiries")
    public List<EnquiryRow> enquiries() {
        return enquiryRepo.findAllByOrderByCreatedAtDesc().stream().map(e -> {
            Account a = accountRepo.findById(e.getAccountId()).orElse(null);
            return new EnquiryRow(e.getId(), e.getAccountId(), a == null ? null : a.getEmail(), a == null ? null : a.getName(), e.getKind(),
                    e.getCompany(), e.getTeamSize(), e.getPhone(), e.getMessage(), e.getStatus(), e.getCreatedAt());
        }).toList();
    }

    @PutMapping("/api/admin/enquiries/{id}/done")
    public Map<String, String> done(@PathVariable Long id) {
        PlanEnquiry e = enquiryRepo.findById(id).orElseThrow(() -> new IllegalArgumentException("Enquiry not found"));
        e.setStatus("DONE");
        enquiryRepo.save(e);
        return Map.of("status", "DONE");
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> badRequest(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("error", String.valueOf(e.getMessage())));
    }
}
