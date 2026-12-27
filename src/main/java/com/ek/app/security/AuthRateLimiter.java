package com.ek.app.security;

import java.io.IOException;
import java.time.Clock;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Sign-up is open to any Google account, so the two sign-in endpoints are public and can be hammered. This slows that down:
 * at most {@code auth.rate-limit.max} sign-in attempts per client address in {@code auth.rate-limit.window-seconds}.
 * Over the limit the answer is 429 with a plain sentence. It guards staff password guessing too. The client address is the
 * real visitor behind Caddy (forward headers are switched on in the cloud profile). Counts live in memory and reset on restart.
 * Set max to 0 to switch it off.
 */
@Component
public class AuthRateLimiter extends OncePerRequestFilter {

    private final int max;
    private final long windowMillis;
    private final Clock clock;
    private final Map<String, Deque<Long>> attempts = new ConcurrentHashMap<>();

    @Autowired
    public AuthRateLimiter(@Value("${auth.rate-limit.max:30}") int max,
            @Value("${auth.rate-limit.window-seconds:600}") int windowSeconds) {
        this(max, windowSeconds, Clock.systemUTC());
    }

    AuthRateLimiter(int max, int windowSeconds, Clock clock) {
        this.max = max;
        this.windowMillis = windowSeconds * 1000L;
        this.clock = clock;
    }

    /** Only the sign-in posts are limited. Everything else (including the page's own config lookup) passes untouched. */
    static boolean limited(String method, String path) {
        return "POST".equals(method) && ("/api/auth/login".equals(path) || "/api/auth/google".equals(path));
    }

    /** True when this attempt is allowed, and counts it. */
    boolean allow(String client) {
        if (max <= 0) return true;
        long now = clock.millis();
        if (attempts.size() > 10_000) attempts.entrySet().removeIf(e -> stale(e.getValue(), now));
        Deque<Long> q = attempts.computeIfAbsent(client, k -> new ArrayDeque<>());
        synchronized (q) {
            while (!q.isEmpty() && now - q.peekFirst() >= windowMillis) q.pollFirst();
            if (q.size() >= max) return false;
            q.addLast(now);
            return true;
        }
    }

    private boolean stale(Deque<Long> q, long now) {
        synchronized (q) {
            return q.isEmpty() || now - q.peekLast() >= windowMillis;
        }
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain) throws ServletException, IOException {
        if (limited(req.getMethod(), req.getRequestURI()) && !allow(req.getRemoteAddr())) {
            res.setStatus(429);
            res.setContentType("application/json");
            res.setHeader("Retry-After", String.valueOf(windowMillis / 1000));
            res.getWriter().write("{\"message\":\"Too many sign-in attempts. Please wait a few minutes and try again.\"}");
            return;
        }
        chain.doFilter(req, res);
    }
}
