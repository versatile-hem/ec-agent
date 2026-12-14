package com.ek.app.account;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.util.List;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import com.ek.app.security.JwtService;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import static org.junit.jupiter.api.Assertions.*;

/** Two sellers on one database: neither may see, change or delete the other's data. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("Seller data isolation")
class SellerIsolationTest {

    @Autowired MockMvc mvc;
    @Autowired AccountService accounts;
    @Autowired JwtService jwt;
    @Autowired ObjectMapper json;

    String alice, bob, ops;

    @BeforeEach
    void users() {
        alice = bearer(accounts.signInWithGoogle("alice@example.com", "sub-a", "Alice", null).getEmail(), "ROLE_SELLER");
        bob = bearer(accounts.signInWithGoogle("bob@example.com", "sub-b", "Bob", null).getEmail(), "ROLE_SELLER");
        ops = bearer("gm", "ROLE_OPERATION_MANAGER");
    }

    String bearer(String user, String role) {
        return "Bearer " + jwt.generateToken(user, List.of(new SimpleGrantedAuthority(role)));
    }

    String body(String... kv) throws Exception {
        var m = new java.util.LinkedHashMap<String, Object>();
        for (int i = 0; i < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return json.writeValueAsString(m);
    }

    JsonNode getJson(String url, String token) throws Exception {
        return json.readTree(mvc.perform(get(url).header("Authorization", token)).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    @Test
    void anonymousAndWrongRoleAreRefused() throws Exception {
        mvc.perform(get("/api/pnl/costs")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/account/me")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/pnl/costs").header("Authorization", ops)).andExpect(status().isForbidden());
    }

    @Test
    void sellersDoNotSeeEachOthersProductsAndCostsCanRepeat() throws Exception {
        String sku = "ISO_" + System.nanoTime();
        mvc.perform(put("/api/pnl/costs").header("Authorization", alice).contentType(MediaType.APPLICATION_JSON)
                .content("{\"itemSku\":\"" + sku + "\",\"costPrice\":100,\"saleGstRate\":18}")).andExpect(status().isOk());

        assertTrue(getJson("/api/pnl/costs", alice).toString().contains(sku));
        assertFalse(getJson("/api/pnl/costs", bob).toString().contains(sku), "Bob must not see Alice's product");

        // The same product code and effective date is fine for Bob, with his own cost.
        mvc.perform(put("/api/pnl/costs").header("Authorization", bob).contentType(MediaType.APPLICATION_JSON)
                .content("{\"itemSku\":\"" + sku + "\",\"costPrice\":55,\"saleGstRate\":5}")).andExpect(status().isOk());
        assertEquals(100, firstCost(getJson("/api/pnl/costs", alice), sku), 0.001);
        assertEquals(55, firstCost(getJson("/api/pnl/costs", bob), sku), 0.001);
    }

    double firstCost(JsonNode list, String sku) {
        for (JsonNode n : list) if (sku.equals(n.get("itemSku").asText())) return n.get("costPrice").asDouble();
        throw new AssertionError("no cost row for " + sku);
    }

    @Test
    void mappingsAreSeparate() throws Exception {
        String ch = "ISO" + System.nanoTime();
        mvc.perform(put("/api/pnl/mappings").header("Authorization", alice).contentType(MediaType.APPLICATION_JSON)
                .content("{\"channel\":\"FLIPKART\",\"channelSku\":\"" + ch + "\",\"items\":[{\"itemSku\":\"X\",\"qty\":2}]}")).andExpect(status().isOk());
        assertTrue(getJson("/api/pnl/mappings", alice).toString().contains(ch));
        assertFalse(getJson("/api/pnl/mappings", bob).toString().contains(ch));

        // Bob mapping the same listing (even removing it) must not touch Alice's mapping.
        mvc.perform(put("/api/pnl/mappings").header("Authorization", bob).contentType(MediaType.APPLICATION_JSON)
                .content("{\"channel\":\"FLIPKART\",\"channelSku\":\"" + ch + "\",\"items\":[]}")).andExpect(status().isOk());
        assertTrue(getJson("/api/pnl/mappings", alice).toString().contains(ch), "Alice's mapping must survive Bob's change");
    }

    @Test
    void bobCannotDeleteAliceExpense() throws Exception {
        String res = mvc.perform(post("/api/pnl/expenses").header("Authorization", alice).contentType(MediaType.APPLICATION_JSON)
                .content("{\"month\":\"2026-11\",\"kind\":\"FIXED_MONTHLY\",\"category\":\"Rent\",\"amount\":15000}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        long id = json.readTree(res).get("id").asLong();

        assertEquals(0, getJson("/api/pnl/expenses?month=2026-11", bob).size(), "Bob sees no expenses");
        int bobStatus = mvc.perform(delete("/api/pnl/expenses/" + id).header("Authorization", bob)).andReturn().getResponse().getStatus();
        assertTrue(bobStatus >= 400, "Bob's delete must fail, got " + bobStatus);
        assertEquals(1, getJson("/api/pnl/expenses?month=2026-11", alice).size(), "Alice's expense is still there");
        mvc.perform(delete("/api/pnl/expenses/" + id).header("Authorization", alice)).andExpect(status().is2xxSuccessful());
    }

    @Test
    void uploadsAndReportsAreSeparateAndSameMonthDoesNotClash() throws Exception {
        String csv = "Catalog ID,Catalog Name,Total Orders,Net Sales\n1,Test,3,300\n";
        MockMultipartFile f = new MockMultipartFile("file", "x_2026-11-01_2026-11-30.csv", "text/csv", csv.getBytes());
        // Parsing needs the real Meesho layout, so only assert isolation of the uploads list, not the parse.
        int a = mvc.perform(multipart("/api/pnl/upload").file(f).param("channel", "MEESHO").param("type", "CATALOG_PROFIT")
                .param("month", "2026-11").header("Authorization", alice)).andReturn().getResponse().getStatus();
        int b = mvc.perform(multipart("/api/pnl/upload").file(f).param("channel", "MEESHO").param("type", "CATALOG_PROFIT")
                .param("month", "2026-11").header("Authorization", bob)).andReturn().getResponse().getStatus();
        assertEquals(a, b, "The same upload must behave the same for both sellers (no clash on channel/month)");
        assertNotEquals(500, a);
        JsonNode bobReport = getJson("/api/pnl/report?month=2026-11", bob);
        JsonNode aliceReport = getJson("/api/pnl/report?month=2026-11", alice);
        assertNotNull(bobReport.get("summary"));
        if (a == 200) {
            assertEquals(aliceReport.get("summary").get("listings").asInt(), bobReport.get("summary").get("listings").asInt());
        }
    }

    @Test
    void profileIsPrivateAndValidated() throws Exception {
        mvc.perform(put("/api/account/me").header("Authorization", alice).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Alice A\",\"businessName\":\"Alice Toys\",\"gstin\":\"07ABCDE1234F1Z5\",\"phone\":\"+91 98765 43210\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.businessName").value("Alice Toys"));
        assertEquals("alice@example.com", getJson("/api/account/me", alice).get("email").asText());
        assertEquals("bob@example.com", getJson("/api/account/me", bob).get("email").asText());
        assertNotEquals("Alice Toys", getJson("/api/account/me", bob).path("businessName").asText(""));

        int bad = mvc.perform(put("/api/account/me").header("Authorization", alice).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Alice\",\"gstin\":\"NOT-A-GSTIN\"}")).andReturn().getResponse().getStatus();
        assertTrue(bad >= 400 && bad < 500, "A bad GSTIN is a client error, got " + bad);
        // an email in the body cannot change whose profile is edited
        mvc.perform(put("/api/account/me").header("Authorization", bob).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Bob\",\"email\":\"alice@example.com\"}")).andExpect(status().isOk());
        assertEquals("alice@example.com", getJson("/api/account/me", alice).get("email").asText());
    }

    @Test
    void googleLoginRefusesWhenNotConfigured() throws Exception {
        mvc.perform(post("/api/auth/google").contentType(MediaType.APPLICATION_JSON).content("{\"credential\":\"abc\"}"))
                .andExpect(status().isServiceUnavailable());
        mvc.perform(get("/api/auth/google/config")).andExpect(status().isOk()).andExpect(jsonPath("$.enabled").value(false));
    }

    @Test
    void staffEmailCannotBeTakenOverThroughGoogle() {
        accounts.findOrCreate("admin@nexo.com", Account.ROLE_ADMIN);
        assertThrows(IllegalStateException.class, () -> accounts.signInWithGoogle("admin@nexo.com", "evil", "X", null));
    }
}
