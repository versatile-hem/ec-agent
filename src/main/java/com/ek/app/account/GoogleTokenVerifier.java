package com.ek.app.account;

import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.stereotype.Component;

/** Checks a Google sign-in token: Google's signature, our client id, issuer, expiry and a verified email. */
@Component
public class GoogleTokenVerifier {

    public record GoogleIdentity(String email, String sub, String name, String picture) {
    }

    private static final String JWKS = "https://www.googleapis.com/oauth2/v3/certs";

    private final String clientId;
    private volatile NimbusJwtDecoder decoder;

    public GoogleTokenVerifier(@Value("${google.client-id:}") String clientId) {
        this.clientId = clientId == null ? "" : clientId.trim();
    }

    public boolean configured() {
        return !clientId.isEmpty();
    }

    public GoogleIdentity verify(String idToken) {
        if (!configured()) throw new IllegalStateException("Google sign-in is not configured (set google.client-id)");
        Jwt jwt = decoder().decode(idToken);
        if (!Boolean.TRUE.equals(jwt.getClaimAsBoolean("email_verified"))) {
            throw new IllegalArgumentException("Your Google email is not verified");
        }
        String email = jwt.getClaimAsString("email");
        if (email == null || email.isBlank()) throw new IllegalArgumentException("The Google token has no email");
        return new GoogleIdentity(email, jwt.getSubject(), jwt.getClaimAsString("name"), jwt.getClaimAsString("picture"));
    }

    private NimbusJwtDecoder decoder() {
        NimbusJwtDecoder d = decoder;
        if (d == null) {
            synchronized (this) {
                if (decoder == null) {
                    NimbusJwtDecoder n = NimbusJwtDecoder.withJwkSetUri(JWKS).build();
                    OAuth2TokenValidator<Jwt> issuer = jwt -> {
                        String iss = jwt.getIssuer() == null ? "" : jwt.getIssuer().toString();
                        return iss.equals("https://accounts.google.com") || iss.equals("accounts.google.com")
                                ? OAuth2TokenValidatorResult.success()
                                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Wrong issuer", null));
                    };
                    OAuth2TokenValidator<Jwt> audience = jwt -> {
                        List<String> aud = jwt.getAudience();
                        return aud != null && aud.contains(clientId)
                                ? OAuth2TokenValidatorResult.success()
                                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Token is for another app", null));
                    };
                    n.setJwtValidator(new DelegatingOAuth2TokenValidator<>(new JwtTimestampValidator(), issuer, audience));
                    decoder = n;
                }
                d = decoder;
            }
        }
        return d;
    }
}
