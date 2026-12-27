package com.ek.app.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class AuthRateLimiterTest {

    /** A clock the test can move. */
    private static class Tick extends Clock {
        long now = 1_000_000L;
        @Override public java.time.ZoneId getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId z) { return this; }
        @Override public Instant instant() { return Instant.ofEpochMilli(now); }
    }

    @Test
    void onlyTheTwoSignInPostsAreLimited() {
        assertTrue(AuthRateLimiter.limited("POST", "/api/auth/login"));
        assertTrue(AuthRateLimiter.limited("POST", "/api/auth/google"));
        assertFalse(AuthRateLimiter.limited("GET", "/api/auth/google/config"));
        assertFalse(AuthRateLimiter.limited("GET", "/api/auth/login"));
        assertFalse(AuthRateLimiter.limited("POST", "/api/pnl/costs"));
    }

    @Test
    void allowsUpToTheLimitThenRefusesUntilTheWindowPasses() {
        Tick t = new Tick();
        AuthRateLimiter l = new AuthRateLimiter(3, 600, t);
        assertTrue(l.allow("1.1.1.1"));
        assertTrue(l.allow("1.1.1.1"));
        assertTrue(l.allow("1.1.1.1"));
        assertFalse(l.allow("1.1.1.1"), "fourth attempt in the window");
        t.now += 599_000;
        assertFalse(l.allow("1.1.1.1"), "still inside the window");
        t.now += 2_000;
        assertTrue(l.allow("1.1.1.1"), "window has passed");
    }

    @Test
    void oneVisitorBeingBlockedDoesNotBlockAnother() {
        AuthRateLimiter l = new AuthRateLimiter(1, 600, new Tick());
        assertTrue(l.allow("1.1.1.1"));
        assertFalse(l.allow("1.1.1.1"));
        assertTrue(l.allow("2.2.2.2"));
    }

    @Test
    void zeroSwitchesItOff() {
        AuthRateLimiter l = new AuthRateLimiter(0, 600, new Tick());
        for (int i = 0; i < 100; i++) assertTrue(l.allow("1.1.1.1"));
    }

    @Test
    void theFilterAnswers429WithAPlainSentenceAndLetsOtherCallsThrough() throws Exception {
        AuthRateLimiter l = new AuthRateLimiter(1, 600, new Tick());
        for (int i = 0; i < 2; i++) {
            MockHttpServletRequest req = new MockHttpServletRequest("POST", "/api/auth/google");
            req.setRequestURI("/api/auth/google");
            req.setRemoteAddr("9.9.9.9");
            MockHttpServletResponse res = new MockHttpServletResponse();
            MockFilterChain chain = new MockFilterChain();
            l.doFilter(req, res, chain);
            if (i == 0) {
                assertEquals(200, res.getStatus());
                assertNotNull(chain.getRequest(), "first attempt reaches the app");
            } else {
                assertEquals(429, res.getStatus());
                assertEquals(null, chain.getRequest(), "second attempt never reaches the app");
                assertTrue(res.getContentAsString().contains("Too many sign-in attempts"));
                assertEquals("600", res.getHeader("Retry-After"));
            }
        }
        MockHttpServletRequest other = new MockHttpServletRequest("GET", "/api/auth/google/config");
        other.setRequestURI("/api/auth/google/config");
        other.setRemoteAddr("9.9.9.9");
        MockFilterChain chain = new MockFilterChain();
        l.doFilter(other, new MockHttpServletResponse(), chain);
        assertNotNull(chain.getRequest());
    }

    private static void assertNotNull(Object o, String m) {
        org.junit.jupiter.api.Assertions.assertNotNull(o, m);
    }

    private static void assertNotNull(Object o) {
        org.junit.jupiter.api.Assertions.assertNotNull(o);
    }
}
