package com.ek.app.account;

import java.time.Instant;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import lombok.RequiredArgsConstructor;

/** The signed-in person's own profile. There is no id in the URL, so nobody can open another account. */
@RestController
@RequestMapping("/api/account")
@RequiredArgsConstructor
public class AccountController {

    public record Profile(String email, String name, String pictureUrl, String businessName, String gstin, String phone,
            String role, Instant memberSince, Instant lastLoginAt, boolean googleLinked) {
        static Profile of(Account a) {
            return new Profile(a.getEmail(), a.getName(), a.getPictureUrl(), a.getBusinessName(), a.getGstin(), a.getPhone(),
                    a.getRole(), a.getCreatedAt(), a.getLastLoginAt(), a.getGoogleSub() != null);
        }
    }

    public record ProfileUpdate(String name, String businessName, String gstin, String phone) {
    }

    private final CurrentAccount current;
    private final AccountService accounts;

    @GetMapping("/me")
    public Profile me() {
        return Profile.of(current.get());
    }

    @PutMapping("/me")
    public Profile update(@RequestBody ProfileUpdate b) {
        return Profile.of(accounts.updateProfile(current.id(), b.name(), b.businessName(), b.gstin(), b.phone()));
    }

    /** A bad value (for example a wrong GSTIN) comes back as a 400 with a message the page can show. */
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<Map<String, String>> badRequest(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(Map.of("error", String.valueOf(e.getMessage())));
    }
}
