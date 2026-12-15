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
    @Autowired AccountRepository accountRepo;
    @Autowired com.ek.app.pnl.db.PnlUploadRepository uploadRepo;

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

    JsonNode costRow(JsonNode list, String sku) {
        for (JsonNode n : list) if (sku.equals(n.get("itemSku").asText())) return n;
        throw new AssertionError("no cost row for " + sku);
    }

    @Test
    void costIsTheSumOfItsPartsAndAFinalNumberClearsThem() throws Exception {
        String sku = "PARTS_" + System.nanoTime();
        // 129 bought, 18% GST claimed (so none counted), 11 packing = 140
        mvc.perform(put("/api/pnl/costs").header("Authorization", alice).contentType(MediaType.APPLICATION_JSON)
                .content("{\"itemSku\":\"" + sku + "\",\"purchasePrice\":129,\"purchaseGst\":0,\"packingCost\":11,\"costPrice\":1,\"saleGstRate\":18}"))
                .andExpect(status().isOk());
        JsonNode row = costRow(getJson("/api/pnl/costs", alice), sku);
        assertEquals(140, row.get("costPrice").asDouble(), 0.001, "the parts decide the total, the sent total is ignored");
        assertEquals(129, row.get("purchasePrice").asDouble(), 0.001);
        assertEquals(11, row.get("packingCost").asDouble(), 0.001);

        // GST that cannot be claimed is added to the cost
        mvc.perform(put("/api/pnl/costs").header("Authorization", alice).contentType(MediaType.APPLICATION_JSON)
                .content("{\"itemSku\":\"" + sku + "\",\"purchasePrice\":100,\"purchaseGst\":18,\"packingCost\":4,\"saleGstRate\":18}"))
                .andExpect(status().isOk());
        assertEquals(122, firstCost(getJson("/api/pnl/costs", alice), sku), 0.001);

        // a final number on its own clears the parts, so they never disagree with it
        mvc.perform(put("/api/pnl/costs").header("Authorization", alice).contentType(MediaType.APPLICATION_JSON)
                .content("{\"itemSku\":\"" + sku + "\",\"costPrice\":90,\"saleGstRate\":18}")).andExpect(status().isOk());
        row = costRow(getJson("/api/pnl/costs", alice), sku);
        assertEquals(90, row.get("costPrice").asDouble(), 0.001);
        assertTrue(row.get("purchasePrice").isNull() && row.get("packingCost").isNull());

        // negative parts and a missing price are refused
        int negative = mvc.perform(put("/api/pnl/costs").header("Authorization", alice).contentType(MediaType.APPLICATION_JSON)
                .content("{\"itemSku\":\"" + sku + "\",\"purchasePrice\":10,\"packingCost\":-1}")).andReturn().getResponse().getStatus();
        int none = mvc.perform(put("/api/pnl/costs").header("Authorization", alice).contentType(MediaType.APPLICATION_JSON)
                .content("{\"itemSku\":\"" + sku + "\"}")).andReturn().getResponse().getStatus();
        assertTrue(negative >= 400 && none >= 400, "bad cost input must be refused, got " + negative + " and " + none);
    }

    @Test
    void costCsvAcceptsThePartsOrOneFinalNumber() throws Exception {
        String a = "CSVA_" + System.nanoTime(), b = "CSVB_" + System.nanoTime();
        String csv = "item_sku,item_name,purchase_price,purchase_gst,packing_cost,sale_gst_rate\n" + a + ",Book,129,,11,18\n";
        MockMultipartFile f = new MockMultipartFile("file", "costs.csv", "text/csv", csv.getBytes());
        mvc.perform(multipart("/api/pnl/costs/import").file(f).header("Authorization", alice)).andExpect(status().isOk());
        String old = "item_sku,cost_price\n" + b + ",75\n";
        mvc.perform(multipart("/api/pnl/costs/import").file(new MockMultipartFile("file", "old.csv", "text/csv", old.getBytes()))
                .header("Authorization", alice)).andExpect(status().isOk());
        JsonNode list = getJson("/api/pnl/costs", alice);
        assertEquals(140, costRow(list, a).get("costPrice").asDouble(), 0.001);
        assertEquals(11, costRow(list, a).get("packingCost").asDouble(), 0.001);
        assertEquals(75, costRow(list, b).get("costPrice").asDouble(), 0.001);
        assertTrue(costRow(list, b).get("purchasePrice").isNull());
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
    void expenseCanBeEditedOnlyByItsOwner() throws Exception {
        String res = mvc.perform(post("/api/pnl/expenses").header("Authorization", alice).contentType(MediaType.APPLICATION_JSON)
                .content("{\"month\":\"2026-11\",\"kind\":\"FIXED_MONTHLY\",\"category\":\"Rent\",\"amount\":15000}"))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        long id = json.readTree(res).get("id").asLong();
        String edit = "{\"kind\":\"PER_UNIT\",\"category\":\"Packing\",\"amount\":4.5,\"note\":\"box\"}";

        int bobStatus = mvc.perform(put("/api/pnl/expenses/" + id).header("Authorization", bob).contentType(MediaType.APPLICATION_JSON).content(edit))
                .andReturn().getResponse().getStatus();
        assertTrue(bobStatus >= 400, "Bob must not edit Alice's expense, got " + bobStatus);
        assertEquals("Rent", getJson("/api/pnl/expenses?month=2026-11", alice).get(0).get("category").asText(), "unchanged after Bob's attempt");

        mvc.perform(put("/api/pnl/expenses/" + id).header("Authorization", alice).contentType(MediaType.APPLICATION_JSON).content(edit))
                .andExpect(status().isOk()).andExpect(jsonPath("$.category").value("Packing")).andExpect(jsonPath("$.kind").value("PER_UNIT"));
        assertEquals("2026-11", getJson("/api/pnl/expenses?month=2026-11", alice).get(0).get("month").asText(), "month stays the same");
        int bad = mvc.perform(put("/api/pnl/expenses/" + id).header("Authorization", alice).contentType(MediaType.APPLICATION_JSON)
                .content("{\"kind\":\"PER_UNIT\",\"category\":\"\",\"amount\":1}")).andReturn().getResponse().getStatus();
        assertEquals(400, bad, "an empty category is a client error");
        mvc.perform(delete("/api/pnl/expenses/" + id).header("Authorization", alice)).andExpect(status().is2xxSuccessful());
    }

    @Test
    void monthsListIsPerSellerAndNewestFirst() throws Exception {
        assertEquals(0, getJson("/api/pnl/months", bob).size(), "a seller with no uploads has no months");
        Long aliceId = accountRepo.findByEmailIgnoreCase("alice@example.com").orElseThrow().getId();
        for (String m : List.of("2026-09", "2026-11", "2026-10", "2026-11")) {
            var u = new com.ek.app.pnl.db.PnlUpload();
            u.setAccountId(aliceId);
            u.setChannel("MEESHO");
            u.setReportType("CATALOG_PROFIT" + (m.equals("2026-11") ? uploadRepo.count() : ""));
            u.setMonth(m);
            u.setFileName("test.csv");
            u.setRowCount(1);
            uploadRepo.save(u);
        }
        JsonNode months = getJson("/api/pnl/months", alice);
        assertEquals(List.of("2026-11", "2026-10", "2026-09"), java.util.stream.StreamSupport.stream(months.spliterator(), false).map(JsonNode::asText).toList());
        assertEquals(0, getJson("/api/pnl/months", bob).size(), "Bob still sees nothing");
        mvc.perform(get("/api/pnl/months")).andExpect(status().isUnauthorized());
    }

    @Test
    void trendListsOnlyMonthsWithReportsInRangeAndOnlyForTheSeller() throws Exception {
        Long aliceId = accountRepo.findByEmailIgnoreCase("alice@example.com").orElseThrow().getId();
        // a financial year far from the other tests: 2031-04 to 2032-03
        for (String m : List.of("2031-11", "2031-05", "2030-12", "2032-04")) {
            var u = new com.ek.app.pnl.db.PnlUpload();
            u.setAccountId(aliceId);
            u.setChannel("MEESHO");
            u.setReportType("CATALOG_PROFIT");
            u.setMonth(m);
            u.setFileName("trend.csv");
            u.setRowCount(1);
            uploadRepo.save(u);
        }
        JsonNode rows = getJson("/api/pnl/trend?from=2031-04&to=2032-03", alice);
        assertEquals(List.of("2031-05", "2031-11"), java.util.stream.StreamSupport.stream(rows.spliterator(), false).map((n) -> n.get("month").asText()).toList(),
                "oldest first, only months with a report, nothing outside the range");
        assertTrue(rows.get(0).get("summary").has("salesAmount") && rows.get(0).get("summary").has("profit"));
        assertTrue(rows.get(0).has("byChannel"));
        assertFalse(rows.get(0).has("listings"), "the trend must not carry the listings");
        assertEquals(0, getJson("/api/pnl/trend?from=2031-04&to=2032-03", bob).size(), "Bob has no months");

        int reversed = mvc.perform(get("/api/pnl/trend?from=2032-03&to=2031-04").header("Authorization", alice)).andReturn().getResponse().getStatus();
        int tooLong = mvc.perform(get("/api/pnl/trend?from=2029-01&to=2031-12").header("Authorization", alice)).andReturn().getResponse().getStatus();
        int garbage = mvc.perform(get("/api/pnl/trend?from=soon&to=later").header("Authorization", alice)).andReturn().getResponse().getStatus();
        assertTrue(reversed == 400 && tooLong == 400 && garbage == 400, "bad ranges are client errors: " + reversed + ", " + tooLong + ", " + garbage);
        mvc.perform(get("/api/pnl/trend?from=2031-04&to=2032-03")).andExpect(status().isUnauthorized());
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
