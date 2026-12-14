package com.ek.app.account;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.ek.app.security.JwtService;

import lombok.extern.slf4j.Slf4j;

/** "Continue with Google": the page sends Google's ID token, we check it and hand back our own session token. */
@RestController
@RequestMapping("/api/auth/google")
@Slf4j
public class GoogleAuthController {

    public record GoogleLogin(String credential) {
    }

    private final GoogleTokenVerifier verifier;
    private final AccountService accounts;
    private final JwtService jwtService;
    private final Set<String> allowedEmails;

    public GoogleAuthController(GoogleTokenVerifier verifier, AccountService accounts, JwtService jwtService,
            @Value("${signup.allowed-emails:}") String allowed) {
        this.verifier = verifier;
        this.accounts = accounts;
        this.jwtService = jwtService;
        this.allowedEmails = Arrays.stream(allowed.split(",")).map(s -> s.trim().toLowerCase(Locale.ROOT))
                .filter(s -> !s.isEmpty()).collect(Collectors.toSet());
    }

    /** Public: lets the page know whether to show the Google button, and whether sign-up is invite-only. */
    @GetMapping("/config")
    public Map<String, Object> config(@Value("${google.client-id:}") String clientId) {
        return Map.of("enabled", verifier.configured(), "clientId", clientId == null ? "" : clientId.trim(),
                "inviteOnly", !allowedEmails.isEmpty());
    }

    @PostMapping
    public Map<String, Object> login(@RequestBody GoogleLogin body) {
        if (!verifier.configured()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Google sign-in is not set up yet");
        }
        if (body == null || body.credential() == null || body.credential().isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "No Google credential was sent");
        }
        GoogleTokenVerifier.GoogleIdentity id;
        try {
            id = verifier.verify(body.credential());
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, e.getMessage());
        } catch (RuntimeException e) {
            log.warn("Google token rejected: {}", e.getMessage());
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Google sign-in could not be verified");
        }
        String email = AccountService.clean(id.email());
        if (!allowedEmails.isEmpty() && !allowedEmails.contains(email)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Tamqor is invite-only for now. Ask us to add " + email + ".");
        }
        Account a;
        try {
            a = accounts.signInWithGoogle(email, id.sub(), id.name(), id.picture());
        } catch (IllegalStateException e) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, e.getMessage());
        }
        List<GrantedAuthority> auth = List.of(new SimpleGrantedAuthority("ROLE_" + a.getRole()));
        return Map.of("token", jwtService.generateToken(a.getEmail(), auth), "roles", List.of(a.getRole()), "email", a.getEmail());
    }
}
