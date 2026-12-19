package com.ek.app.autolabel;

import java.nio.charset.StandardCharsets;
import java.security.Key;
import java.time.Instant;
import java.util.Date;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;

/**
 * Sign-in for the print app: client id + secret in, a short-lived token out. The token is signed with a different
 * key from the web app's, so an agent token can never be used as a seller's login or the other way round.
 */
@Service
public class AgentTokens {

    static final long TTL_SECONDS = 30 * 60;
    private static final int MAX_FAILS = 5;
    private static final long LOCK_SECONDS = 60;

    private final Key key;
    private final LabelAgentRepo agents;
    private final ConcurrentHashMap<String, long[]> fails = new ConcurrentHashMap<>(); // clientId -> {count, lockedUntilEpoch}

    public AgentTokens(@Value("${security.jwt.secret:dev-secret-key-change-this-to-a-long-random-value-1234567890}") String secret,
                       LabelAgentRepo agents) {
        this.key = Keys.hmacShaKeyFor((secret + "|label-agent").getBytes(StandardCharsets.UTF_8));
        this.agents = agents;
    }

    public record Issued(String accessToken, long expiresInSeconds) {
    }

    public Issued issue(String clientId, String clientSecret) {
        String id = clientId == null ? "" : clientId.trim();
        long now = Instant.now().getEpochSecond();
        long[] f = fails.computeIfAbsent(id, k -> new long[2]);
        if (f[1] > now) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "Too many wrong attempts. Try again in a minute.");
        }
        LabelAgent a = agents.findByClientId(id).orElse(null);
        boolean ok = a != null && !a.isRevoked() && clientSecret != null
                && java.security.MessageDigest.isEqual(a.getSecretHash().getBytes(StandardCharsets.UTF_8), SecretBox.sha256Hex(clientSecret).getBytes(StandardCharsets.UTF_8));
        if (!ok) {
            if (++f[0] >= MAX_FAILS) {
                f[0] = 0;
                f[1] = now + LOCK_SECONDS;
            }
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Wrong client id or secret, or this agent was removed");
        }
        f[0] = 0;
        String token = Jwts.builder().setSubject(a.getClientId()).claim("typ", "label-agent")
                .setIssuedAt(Date.from(Instant.ofEpochSecond(now))).setExpiration(Date.from(Instant.ofEpochSecond(now + TTL_SECONDS)))
                .signWith(key, SignatureAlgorithm.HS256).compact();
        return new Issued(token, TTL_SECONDS);
    }

    /** The agent behind an "Authorization: Bearer ..." header, or 401. A removed agent stops working at once. */
    public LabelAgent authenticate(String header) {
        if (header == null || !header.startsWith("Bearer ")) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in first");
        }
        try {
            Claims c = Jwts.parserBuilder().setSigningKey(key).build().parseClaimsJws(header.substring(7)).getBody();
            if (!"label-agent".equals(c.get("typ"))) {
                throw new IllegalArgumentException("wrong token type");
            }
            LabelAgent a = agents.findByClientId(c.getSubject()).orElseThrow();
            if (a.isRevoked()) {
                throw new IllegalStateException("revoked");
            }
            return a;
        } catch (RuntimeException e) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in again");
        }
    }
}
