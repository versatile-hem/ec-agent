package com.ek.app.account;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import com.ek.app.security.JwtService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** The 15 day trial, the PRO plan, what an ended plan can still do, and who may switch plans. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("Subscriptions")
class SubscriptionTest {

    @Autowired MockMvc mvc;
    @Autowired AccountService accounts;
    @Autowired AccountRepository accountRepo;
    @Autowired JwtService jwt;
    @Autowired ObjectMapper json;

    String bearer(String user, String role) {
        return "Bearer " + jwt.generateToken(user, List.of(new SimpleGrantedAuthority(role)));
    }

    /** A brand new seller, so tests never share one. */
    record Seller(Account account, String token) {
    }

    Seller seller() {
        String email = "seller" + System.nanoTime() + "@example.com";
        Account a = accounts.signInWithGoogle(email, "sub" + System.nanoTime(), "Test Seller", null);
        return new Seller(a, bearer(email, "ROLE_SELLER"));
    }

    String staff() {
        String email = "boss" + System.nanoTime() + "@example.com";
        accounts.findOrCreate(email, Account.ROLE_ADMIN);
        return bearer(email, "ROLE_ADMIN");
    }

    JsonNode getJson(String url, String token) throws Exception {
        return json.readTree(mvc.perform(get(url).header("Authorization", token)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    int putCost(String token) throws Exception {
        return mvc.perform(put("/api/pnl/costs").header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                .content("{\"itemSku\":\"SUB_" + System.nanoTime() + "\",\"costPrice\":50,\"saleGstRate\":18}")).andReturn().getResponse().getStatus();
    }

    /** What happens to a change in order and label automation, the paid part. 402 means the plan has ended. */
    int labelChange(String token) throws Exception {
        return mvc.perform(put("/api/autolabel/settings").header("Authorization", token).contentType(MediaType.APPLICATION_JSON)
                .content("{}")).andReturn().getResponse().getStatus();
    }

    void setPlan(String staffToken, Long id, String body) throws Exception {
        mvc.perform(put("/api/admin/accounts/" + id + "/subscription").header("Authorization", staffToken)
                .contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isOk());
    }

    // ------------------------------------------------------------------ the rules themselves (no web layer)

    @Test
    void aTrialIsFifteenDaysAndThenReadOnly() {
        Instant start = Instant.parse("2026-12-01T10:00:00Z");
        Account a = new Account();
        a.setRole(Account.ROLE_SELLER);
        a.setCreatedAt(start);
        a.setPlan(SubscriptionService.TRIAL);
        a.setTrialEndsAt(start.plus(Duration.ofDays(SubscriptionService.TRIAL_DAYS)));

        var first = SubscriptionService.view(a, start);
        assertEquals(SubscriptionService.TRIALING, first.status());
        assertTrue(first.entitled());
        assertEquals(15, first.daysLeft());
        assertEquals(1, SubscriptionService.view(a, start.plus(Duration.ofDays(14)).plusSeconds(60)).daysLeft(), "the last day still says 1, never 0");
        var over = SubscriptionService.view(a, start.plus(Duration.ofDays(15)).plusSeconds(1));
        assertEquals(SubscriptionService.EXPIRED, over.status());
        assertFalse(over.entitled());
        assertNull(over.daysLeft());
    }

    @Test
    void proNeedsAnEndDateAndEnterpriseCanBeOpenEnded() {
        Instant now = Instant.parse("2026-12-15T00:00:00Z");
        Account pro = new Account();
        pro.setRole(Account.ROLE_SELLER);
        pro.setCreatedAt(now);
        pro.setPlan(SubscriptionService.PRO);
        assertFalse(SubscriptionService.view(pro, now).entitled(), "PRO with no paid-until date is not active");
        pro.setPaidUntil(now.plus(Duration.ofDays(30)));
        assertEquals(SubscriptionService.ACTIVE, SubscriptionService.view(pro, now).status());
        assertEquals(30, SubscriptionService.view(pro, now).daysLeft());
        assertEquals(SubscriptionService.EXPIRED, SubscriptionService.view(pro, now.plus(Duration.ofDays(31))).status());

        Account ent = new Account();
        ent.setRole(Account.ROLE_SELLER);
        ent.setCreatedAt(now);
        ent.setPlan(SubscriptionService.ENTERPRISE);
        var open = SubscriptionService.view(ent, now.plus(Duration.ofDays(900)));
        assertTrue(open.entitled());
        assertNull(open.daysLeft());
    }

    @Test
    void aRowFromBeforePlansExistedActsLikeATrialFromItsCreationDate() {
        Account old = new Account();
        old.setRole(Account.ROLE_SELLER);
        old.setCreatedAt(Instant.parse("2026-12-01T00:00:00Z"));
        assertTrue(SubscriptionService.view(old, Instant.parse("2026-12-10T00:00:00Z")).entitled());
        assertFalse(SubscriptionService.view(old, Instant.parse("2026-12-20T00:00:00Z")).entitled());
        Account admin = new Account();
        admin.setRole(Account.ROLE_ADMIN);
        admin.setCreatedAt(Instant.parse("2020-01-01T00:00:00Z"));
        assertTrue(SubscriptionService.view(admin, Instant.parse("2030-01-01T00:00:00Z")).entitled(), "staff are never locked out");
    }

    // ------------------------------------------------------------------ through the API

    @Test
    void aNewSellerStartsAFifteenDayTrialAndCanWorkNormally() throws Exception {
        Seller s = seller();
        JsonNode sub = getJson("/api/account/subscription", s.token());
        assertEquals("TRIAL", sub.get("plan").asText());
        assertEquals("TRIALING", sub.get("status").asText());
        assertTrue(sub.get("entitled").asBoolean());
        assertEquals(15, sub.get("daysLeft").asInt());
        assertEquals(1999, sub.get("proPriceRupees").asInt());
        assertEquals(18, sub.get("gstPercent").asInt());
        assertEquals(200, putCost(s.token()));
        mvc.perform(get("/api/account/subscription")).andExpect(status().isUnauthorized());
    }

    @Test
    void whenTheTrialEndsTheProfitCalculatorStaysFreeAndOnlyLabelAutomationPauses() throws Exception {
        Seller s = seller();
        assertTrue(labelChange(s.token()) != 402, "label automation works during the trial");
        Account a = accountRepo.findById(s.account().getId()).orElseThrow();
        a.setTrialEndsAt(Instant.now().minus(Duration.ofDays(1)));
        accountRepo.save(a);

        JsonNode sub = getJson("/api/account/subscription", s.token());
        assertEquals("EXPIRED", sub.get("status").asText());
        assertFalse(sub.get("entitled").asBoolean());

        // the profit calculator is free forever: reading, downloading AND changing all still work
        getJson("/api/pnl/costs", s.token());
        mvc.perform(get("/api/pnl/report.xlsx").param("month", "2026-11").header("Authorization", s.token())).andExpect(status().isOk());
        assertEquals(200, putCost(s.token()));
        mvc.perform(post("/api/pnl/expenses").header("Authorization", s.token()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"month\":\"2026-11\",\"category\":\"Rent\",\"kind\":\"FIXED_MONTHLY\",\"amount\":100}")).andExpect(status().is2xxSuccessful());

        // order and label automation is the paid part: changing it now answers 402 with a plain sentence
        var refused = mvc.perform(put("/api/autolabel/settings").header("Authorization", s.token()).contentType(MediaType.APPLICATION_JSON)
                .content("{}")).andExpect(status().isPaymentRequired()).andReturn();
        String message = json.readTree(refused.getResponse().getContentAsString()).get("message").asText();
        assertTrue(message.contains("free trial of order and label automation has ended") && message.contains("profit reports stay free"), message);
        // reading its settings, and the profile, still work
        mvc.perform(get("/api/autolabel/settings").header("Authorization", s.token())).andExpect(status().isOk());
        mvc.perform(put("/api/account/me").header("Authorization", s.token()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Still Me\"}")).andExpect(status().isOk());
    }

    @Test
    void staffSwitchAPlanOnByHandAndSellersCannot() throws Exception {
        Seller s = seller();
        Account a = accountRepo.findById(s.account().getId()).orElseThrow();
        a.setTrialEndsAt(Instant.now().minus(Duration.ofDays(2)));
        accountRepo.save(a);
        assertEquals(402, labelChange(s.token()));

        String boss = staff();
        // a seller cannot reach the staff tools, nor change their own plan
        mvc.perform(get("/api/admin/accounts").header("Authorization", s.token())).andExpect(status().isForbidden());
        mvc.perform(put("/api/admin/accounts/" + a.getId() + "/subscription").header("Authorization", s.token())
                .contentType(MediaType.APPLICATION_JSON).content("{\"plan\":\"ENTERPRISE\"}")).andExpect(status().isForbidden());
        mvc.perform(get("/api/admin/accounts")).andExpect(status().isUnauthorized());

        // PRO needs a date, then it works straight away
        mvc.perform(put("/api/admin/accounts/" + a.getId() + "/subscription").header("Authorization", boss)
                .contentType(MediaType.APPLICATION_JSON).content("{\"plan\":\"PRO\"}")).andExpect(status().isBadRequest());
        mvc.perform(put("/api/admin/accounts/" + a.getId() + "/subscription").header("Authorization", boss)
                .contentType(MediaType.APPLICATION_JSON).content("{\"plan\":\"GOLD\"}")).andExpect(status().isBadRequest());
        setPlan(boss, a.getId(), "{\"plan\":\"PRO\",\"paidUntil\":\"" + Instant.now().plus(Duration.ofDays(30)) + "\"}");
        JsonNode sub = getJson("/api/account/subscription", s.token());
        assertEquals("PRO", sub.get("plan").asText());
        assertEquals("ACTIVE", sub.get("status").asText());
        assertTrue(labelChange(s.token()) != 402);

        // the staff list shows them
        boolean listed = false;
        for (JsonNode row : getJson("/api/admin/accounts", boss)) {
            if (row.get("id").asLong() == a.getId()) {
                listed = true;
                assertEquals("PRO", row.get("subscription").get("plan").asText());
            }
        }
        assertTrue(listed);

        // a paid period that ran out is read-only again
        setPlan(boss, a.getId(), "{\"plan\":\"PRO\",\"paidUntil\":\"" + Instant.now().minus(Duration.ofDays(1)) + "\"}");
        assertEquals(402, labelChange(s.token()));
        assertTrue(json.readTree(mvc.perform(put("/api/autolabel/settings").header("Authorization", s.token()).contentType(MediaType.APPLICATION_JSON)
                .content("{}")).andReturn().getResponse().getContentAsString())
                .get("message").asText().contains("plan has ended"));
    }

    @Test
    void staffAreNeverBlockedAndTheirPlanCannotBeChanged() throws Exception {
        String email = "owner" + System.nanoTime() + "@example.com";
        Account owner = accounts.findOrCreate(email, Account.ROLE_ADMIN);
        String token = bearer(email, "ROLE_ADMIN");
        assertEquals("STAFF", getJson("/api/account/subscription", token).get("plan").asText());
        assertEquals(200, putCost(token));
        mvc.perform(put("/api/admin/accounts/" + owner.getId() + "/subscription").header("Authorization", token)
                .contentType(MediaType.APPLICATION_JSON).content("{\"plan\":\"TRIAL\"}")).andExpect(status().isBadRequest());
    }

    @Test
    void enterpriseAndUpgradeRequestsAreSavedValidatedAndLimited() throws Exception {
        Seller s = seller();
        Seller other = seller();
        String boss = staff();
        String ok = "{\"kind\":\"ENTERPRISE\",\"company\":\"Acme Toys\",\"teamSize\":\"10-25\",\"phone\":\"+91 98765 43210\",\"message\":\"We sell on 4 channels\"}";

        mvc.perform(post("/api/account/enquiries").header("Authorization", s.token()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"kind\":\"ENTERPRISE\",\"company\":\"Acme\"}")).andExpect(status().isBadRequest()); // no phone
        mvc.perform(post("/api/account/enquiries").header("Authorization", s.token()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"kind\":\"SOMETHING\",\"phone\":\"1\"}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/account/enquiries").header("Authorization", s.token()).contentType(MediaType.APPLICATION_JSON).content(ok)).andExpect(status().isCreated());
        mvc.perform(post("/api/account/enquiries").header("Authorization", s.token()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"kind\":\"upgrade\",\"phone\":\"9876543210\"}")).andExpect(status().isCreated());
        // asking us to set up order and label automation is a third kind, and still needs a phone number
        Seller packer = seller();
        mvc.perform(post("/api/account/enquiries").header("Authorization", packer.token()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"kind\":\"AUTOMATION\"}")).andExpect(status().isBadRequest());
        mvc.perform(post("/api/account/enquiries").header("Authorization", packer.token()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"kind\":\"automation\",\"phone\":\"9876543210\",\"message\":\"Flipkart, TSC printer\"}")).andExpect(status().isCreated());
        mvc.perform(post("/api/account/enquiries").header("Authorization", s.token()).contentType(MediaType.APPLICATION_JSON).content(ok)).andExpect(status().isCreated());
        mvc.perform(post("/api/account/enquiries").header("Authorization", s.token()).contentType(MediaType.APPLICATION_JSON).content(ok)).andExpect(status().isTooManyRequests());
        mvc.perform(post("/api/account/enquiries").header("Authorization", other.token()).contentType(MediaType.APPLICATION_JSON).content(ok)).andExpect(status().isCreated()); // the limit is per seller

        // a trial that has ended can still ask to be switched on
        Account a = accountRepo.findById(other.account().getId()).orElseThrow();
        a.setTrialEndsAt(Instant.now().minus(Duration.ofDays(3)));
        accountRepo.save(a);
        mvc.perform(post("/api/account/enquiries").header("Authorization", other.token()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"kind\":\"UPGRADE\",\"phone\":\"9876543210\"}")).andExpect(status().isCreated());

        mvc.perform(get("/api/admin/enquiries").header("Authorization", s.token())).andExpect(status().isForbidden());
        long mine = 0;
        Long firstId = null;
        for (JsonNode e : getJson("/api/admin/enquiries", boss)) {
            if (e.get("accountId").asLong() == s.account().getId()) {
                mine++;
                if (firstId == null) firstId = e.get("id").asLong();
                assertEquals(s.account().getEmail(), e.get("email").asText());
                assertEquals("NEW", e.get("status").asText());
            }
        }
        assertEquals(3, mine);
        mvc.perform(put("/api/admin/enquiries/" + firstId + "/done").header("Authorization", boss)).andExpect(status().isOk());
        mvc.perform(put("/api/admin/enquiries/" + firstId + "/done").header("Authorization", s.token())).andExpect(status().isForbidden());
    }
}
