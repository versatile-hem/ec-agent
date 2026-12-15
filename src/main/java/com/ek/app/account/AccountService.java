package com.ek.app.account;

import java.time.Instant;
import java.util.Locale;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class AccountService {

    private static final Pattern GSTIN = Pattern.compile("^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$");

    private final AccountRepository repo;

    public static String clean(String email) {
        return email == null ? null : email.trim().toLowerCase(Locale.ROOT);
    }

    /** The account for this email, created on first use with the given role. Reading it changes nothing. */
    @Transactional
    public Account findOrCreate(String email, String role) {
        String e = clean(email);
        return repo.findByEmailIgnoreCase(e).orElseGet(() -> {
            Account n = new Account();
            n.setEmail(e);
            n.setRole(role);
            n.setCreatedAt(Instant.now());
            if (Account.ROLE_ADMIN.equals(role)) {
                n.setPlan(SubscriptionService.STAFF);
            } else {
                n.setPlan(SubscriptionService.TRIAL);
                n.setTrialEndsAt(n.getCreatedAt().plus(SubscriptionService.TRIAL_DAYS, java.time.temporal.ChronoUnit.DAYS));
            }
            return repo.save(n);
        });
    }

    /** Signs in with a verified Google identity; the first sign-in creates the seller account. */
    @Transactional
    public Account signInWithGoogle(String email, String sub, String name, String picture) {
        Account a = findOrCreate(email, Account.ROLE_SELLER);
        if (Account.ROLE_ADMIN.equals(a.getRole())) {
            throw new IllegalStateException("This email is a staff login. Use the staff sign-in instead of Google.");
        }
        a.setLastLoginAt(Instant.now());
        a.setGoogleSub(sub);
        if (a.getName() == null || a.getName().isBlank()) a.setName(name);
        a.setPictureUrl(picture);
        return repo.save(a);
    }

    /** Only the profile fields a seller may change. Blank means clear. */
    @Transactional
    public Account updateProfile(Long accountId, String name, String businessName, String gstin, String phone) {
        Account a = repo.findById(accountId).orElseThrow(() -> new IllegalArgumentException("Account not found"));
        String g = blankToNull(gstin);
        if (g != null) {
            g = g.toUpperCase(Locale.ROOT);
            if (!GSTIN.matcher(g).matches()) throw new IllegalArgumentException("GSTIN must be 15 characters, like 07ABCDE1234F1Z5");
        }
        String p = blankToNull(phone);
        if (p != null && !p.matches("^[+0-9 ()-]{7,20}$")) throw new IllegalArgumentException("Phone number looks wrong");
        a.setName(limit(blankToNull(name), 255));
        a.setBusinessName(limit(blankToNull(businessName), 255));
        a.setGstin(g);
        a.setPhone(p);
        return repo.save(a);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    private static String limit(String s, int n) {
        return s == null || s.length() <= n ? s : s.substring(0, n);
    }
}
