package com.ek.app;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import jakarta.annotation.PostConstruct;

/** On the cloud profile the app refuses to start with a guessable secret, so a typo can never go live. */
@Component
@Profile("cloud")
public class CloudSafetyCheck {

    private static final java.util.Set<String> KNOWN_BAD = java.util.Set.of("admin123", "password", "changeme", "admin@123", "earendel@54321");

    @Value("${security.jwt.secret}") private String jwtSecret;
    @Value("${staff.admin.password}") private String adminPassword;
    @Value("${spring.datasource.password}") private String dbPassword;

    @PostConstruct
    void check() {
        if (jwtSecret == null || jwtSecret.length() < 32 || jwtSecret.startsWith("dev-secret")) {
            throw new IllegalStateException("JWT_SECRET must be at least 32 random characters (try: openssl rand -base64 48)");
        }
        if (adminPassword == null || adminPassword.length() < 12 || KNOWN_BAD.contains(adminPassword.toLowerCase())) {
            throw new IllegalStateException("STAFF_ADMIN_PASSWORD must be at least 12 characters and not a common password");
        }
        if (dbPassword == null || dbPassword.length() < 12 || KNOWN_BAD.contains(dbPassword.toLowerCase())) {
            throw new IllegalStateException("DB_PASSWORD must be at least 12 characters and not a common password");
        }
    }
}
