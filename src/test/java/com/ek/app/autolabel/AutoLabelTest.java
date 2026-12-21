package com.ek.app.autolabel;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import com.ek.app.account.AccountService;
import com.ek.app.flipkart.fulfillment.domain.FlipkartApiException;
import com.ek.app.flipkart.fulfillment.domain.FlipkartShipmentClient;
import com.ek.app.flipkart.fulfillment.dto.OperationResult;
import com.ek.app.flipkart.fulfillment.dto.PackRequest;
import com.ek.app.flipkart.fulfillment.dto.ShipmentInfo;
import com.ek.app.security.JwtService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** The Flipkart auto-label module against an in-memory Flipkart: modes, safety rules, the print app's API and seller isolation. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@TestPropertySource(properties = { "autolabel.scheduler.enabled=false", "autolabel.label-attempts=1", "autolabel.label-retry-delay-ms=0" })
@DisplayName("Flipkart auto-labels")
class AutoLabelTest {

    /** One fake Flipkart seller account: shipments by id, with the calls it received. */
    static class FakeFlipkart implements FlipkartShipmentClient {
        final Map<String, String> state = new LinkedHashMap<>();           // shipmentId -> APPROVED | PACKED | READY_TO_DISPATCH
        final Map<String, ShipmentInfo> info = new LinkedHashMap<>();
        final List<String> packed = new ArrayList<>();
        final List<String> dispatched = new ArrayList<>();
        final List<String> labelsDownloaded = new ArrayList<>();
        PackRequest lastPack;

        void add(String id, String sku, boolean hold, String dispatchAfter) {
            state.put(id, "APPROVED");
            info.put(id, new ShipmentInfo(id, "LOC1", hold, "2030-01-01T10:00:00+05:30", dispatchAfter,
                    List.of(new ShipmentInfo.OrderItem("OI-" + id, "OD-" + id, sku, 1, "APPROVED")),
                    List.of(new ShipmentInfo.SubShipment("SUB-" + id, List.of(new ShipmentInfo.Package("P1", sku, null))))));
        }

        @Override public List<ShipmentInfo> searchPreDispatch(String st, int max) {
            return state.entrySet().stream().filter(e -> e.getValue().equals(st)).map(e -> info.get(e.getKey())).limit(max).toList();
        }
        @Override public OperationResult pack(PackRequest r) {
            lastPack = r;
            packed.add(r.shipmentId());
            state.put(r.shipmentId(), "PACKED");
            return OperationResult.ok(r.shipmentId());
        }
        @Override public byte[] downloadLabel(String id) {
            labelsDownloaded.add(id);
            return LabelService.testPdf(100, 150);
        }
        @Override public OperationResult markReadyToDispatch(String id, String loc) {
            dispatched.add(id);
            state.put(id, "READY_TO_DISPATCH");
            return OperationResult.ok(id);
        }
    }

    /** Replaces the real Flipkart connection: one fake per application id; the secret "bad" is refused like Flipkart would. */
    @TestConfiguration
    static class Fakes {
        static final Map<String, FakeFlipkart> BY_APP = new ConcurrentHashMap<>();

        @Bean @Primary
        FlipkartClients fakeClients() {
            return new FlipkartClients() {
                @Override public FlipkartShipmentClient forCredentials(String appId, String secret) {
                    if ("bad".equals(secret)) {
                        return new FakeFlipkart() {
                            @Override public List<ShipmentInfo> searchPreDispatch(String st, int max) {
                                throw new FlipkartApiException("Flipkart token request failed with HTTP 401", 401);
                            }
                        };
                    }
                    return BY_APP.computeIfAbsent(appId, k -> new FakeFlipkart());
                }
                @Override public FlipkartShipmentClient forSeller(LabelSettings s) {
                    return BY_APP.computeIfAbsent(s.getFlipkartAppId(), k -> new FakeFlipkart());
                }
            };
        }
    }

    @Autowired MockMvc mvc;
    @Autowired AccountService accounts;
    @Autowired JwtService jwt;
    @Autowired ObjectMapper json;
    @Autowired LabelSettingsRepo settingsRepo;
    @Autowired LabelJobRepo jobsRepo;
    @Autowired Fakes unused;

    // ------------------------------------------------------------------ helpers

    record Seller(String email, String bearer, String appId, FakeFlipkart flipkart) {
    }

    Seller seller() throws Exception {
        String n = Long.toString(System.nanoTime());
        String email = "ls" + n + "@example.com";
        String bearer = "Bearer " + jwt.generateToken(accounts.signInWithGoogle(email, "sub-" + n, "Seller", null).getEmail(), List.of(new SimpleGrantedAuthority("ROLE_SELLER")));
        String appId = "app-" + n;
        Seller s = new Seller(email, bearer, appId, null);
        sPost(s, "/api/autolabel/connect", Map.of("appId", appId, "appSecret", "good")).andExpect(status().isOk());
        return new Seller(email, bearer, appId, Fakes.BY_APP.get(appId));
    }

    org.springframework.test.web.servlet.ResultActions sPost(Seller s, String url, Object body) throws Exception {
        return mvc.perform(post(url).header("Authorization", s.bearer()).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    org.springframework.test.web.servlet.ResultActions sPut(Seller s, String url, Object body) throws Exception {
        return mvc.perform(put(url).header("Authorization", s.bearer()).contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    JsonNode sGet(Seller s, String url) throws Exception {
        return json.readTree(mvc.perform(get(url).header("Authorization", s.bearer())).andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
    }

    JsonNode readJson(org.springframework.test.web.servlet.ResultActions a) throws Exception {
        return json.readTree(a.andReturn().getResponse().getContentAsString());
    }

    /** Box size, GST, pickup location set, so a real run can pack. */
    void configure(Seller s) throws Exception {
        sPut(s, "/api/autolabel/settings", Map.of("locationId", "LOC1", "defLength", 20, "defBreadth", 15, "defHeight", 5, "defWeightKg", "0.4", "defGst", 12)).andExpect(status().isOk());
    }

    Map<String, String> newAgent(Seller s) throws Exception {
        JsonNode a = readJson(sPost(s, "/api/autolabel/agents", Map.of("name", "WAREHOUSE-PC")).andExpect(status().isOk()));
        return Map.of("clientId", a.get("clientId").asText(), "clientSecret", a.get("clientSecret").asText());
    }

    String agentToken(Map<String, String> creds) throws Exception {
        JsonNode t = readJson(mvc.perform(post("/api/agent/token").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(creds))).andExpect(status().isOk()));
        return "Bearer " + t.get("accessToken").asText();
    }

    JsonNode poll(String agentBearer) throws Exception {
        return readJson(mvc.perform(post("/api/agent/poll").header("Authorization", agentBearer).contentType(MediaType.APPLICATION_JSON)
                .content("{\"hostname\":\"WAREHOUSE-PC\",\"version\":\"1.0\",\"printers\":[\"TSC TE244\"]}")).andExpect(status().isOk()));
    }

    void report(String agentBearer, long jobId, boolean ok) throws Exception {
        mvc.perform(post("/api/agent/labels/" + jobId + "/result").header("Authorization", agentBearer).contentType(MediaType.APPLICATION_JSON)
                .content("{\"ok\":" + ok + (ok ? "" : ",\"error\":\"paper out\"") + "}")).andExpect(status().isOk());
    }

    void setMode(Seller s, String mode) throws Exception {
        sPut(s, "/api/autolabel/settings", Map.of("mode", mode, "enabled", true)).andExpect(status().isOk());
    }

    JsonNode checkNow(Seller s) throws Exception {
        return readJson(sPost(s, "/api/autolabel/check-now", Map.of()).andExpect(status().isOk()));
    }

    String statusOf(Seller s, String shipmentId) throws Exception {
        for (JsonNode r : sGet(s, "/api/autolabel/dashboard").get("rows")) {
            if (shipmentId.equals(r.get("shipmentId").asText())) return r.get("status").asText();
        }
        return null;
    }

    long jobId(Seller s, String shipmentId) throws Exception {
        for (JsonNode r : sGet(s, "/api/autolabel/dashboard").get("rows")) {
            if (shipmentId.equals(r.get("shipmentId").asText())) return r.get("id").asLong();
        }
        throw new AssertionError("no row for " + shipmentId);
    }

    // ------------------------------------------------------------------ connecting

    @Test
    void wrongFlipkartCredentialsAreRefusedAndTheSecretIsNeverSentBackOrStoredPlain() throws Exception {
        String n = Long.toString(System.nanoTime());
        Seller x = new Seller("c" + n + "@example.com", "Bearer " + jwt.generateToken(accounts.signInWithGoogle("c" + n + "@example.com", "sub-c" + n, "C", null).getEmail(),
                List.of(new SimpleGrantedAuthority("ROLE_SELLER"))), "app-c" + n, null);
        sPost(x, "/api/autolabel/connect", Map.of("appId", x.appId(), "appSecret", "bad")).andExpect(status().isBadRequest());
        assertFalse(sGet(x, "/api/autolabel/settings").get("connected").asBoolean());

        sPost(x, "/api/autolabel/connect", Map.of("appId", x.appId(), "appSecret", "super-secret-value")).andExpect(status().isOk());
        String view = mvc.perform(get("/api/autolabel/settings").header("Authorization", x.bearer())).andReturn().getResponse().getContentAsString();
        assertTrue(json.readTree(view).get("hasSecret").asBoolean());
        assertFalse(view.contains("super-secret-value"), "the secret must never be sent back");
        LabelSettings stored = settingsRepo.findAll().stream().filter(s -> x.appId().equals(s.getFlipkartAppId())).findFirst().orElseThrow();
        assertNotEquals("super-secret-value", stored.getFlipkartAppSecretEnc());
        assertFalse(stored.getFlipkartAppSecretEnc().contains("super-secret"));
    }

    // ------------------------------------------------------------------ modes

    @Test
    void testRunLooksButNeverChangesAnythingAtFlipkart() throws Exception {
        Seller s = seller();
        configure(s);
        s.flipkart().add("S1", "SKU_A", false, null);
        s.flipkart().add("S2", "SKU_B", false, null);
        JsonNode run = checkNow(s);
        assertTrue(run.get("ran").asBoolean());
        assertEquals("WOULD_PACK", statusOf(s, "S1"));
        assertEquals("WOULD_PACK", statusOf(s, "S2"));
        assertTrue(s.flipkart().packed.isEmpty());
        assertTrue(s.flipkart().labelsDownloaded.isEmpty());
        assertTrue(s.flipkart().dispatched.isEmpty());
        assertTrue(run.get("message").asText().contains("Nothing was changed"));
    }

    @Test
    void missingBoxSizeIsFlaggedThenFixedBySettingADefault() throws Exception {
        Seller s = seller();
        s.flipkart().add("S1", "SKU_A", false, null);
        sPut(s, "/api/autolabel/settings", Map.of("defGst", 12)).andExpect(status().isOk());
        checkNow(s);
        assertEquals("NEEDS_INFO", statusOf(s, "S1"));
        configure(s);
        checkNow(s);
        assertEquals("WOULD_PACK", statusOf(s, "S1"));
    }

    @Test
    void aProductsOwnBoxAndGstWinOverTheDefaultsAndAHeldProductIsNeverPacked() throws Exception {
        Seller s = seller();
        configure(s);
        sPut(s, "/api/autolabel/products", Map.of("sku", "BIG_BOX", "length", 40, "breadth", 30, "height", 20, "weightKg", 2, "gst", 5)).andExpect(status().isOk());
        sPut(s, "/api/autolabel/products", Map.of("sku", "FRAGILE", "hold", true)).andExpect(status().isOk());
        s.flipkart().add("S1", "BIG_BOX", false, null);
        s.flipkart().add("S2", "FRAGILE", false, null);
        sPut(s, "/api/autolabel/settings", Map.of("mode", "ASSISTED", "enabled", false)).andExpect(status().isOk());
        // look-only evaluation first
        checkNow(s);
        assertEquals("HELD", statusOf(s, "S2"));
        // real run with an agent registered
        newAgent(s);
        setMode(s, "ASSISTED");
        checkNow(s);
        assertEquals(List.of("S1"), s.flipkart().packed, "the held product must not be packed");
        PackRequest r = s.flipkart().lastPack;
        assertEquals(0, new BigDecimal("40").compareTo(r.subShipments().get(0).dimensions().length()));
        assertEquals(0, new BigDecimal("5").compareTo(r.taxItems().get(0).taxRate()));
    }

    @Test
    void assistedPacksAndPreparesButPrintsOnlyWhenTheSellerAsksAndDispatchesOnlyAfterPrinting() throws Exception {
        Seller s = seller();
        configure(s);
        Map<String, String> creds = newAgent(s);
        s.flipkart().add("S1", "SKU_A", false, null);
        setMode(s, "ASSISTED");
        checkNow(s);
        assertEquals(List.of("S1"), s.flipkart().packed);
        assertEquals("LABEL_READY", statusOf(s, "S1"));
        String agent = agentToken(creds);
        assertEquals(0, poll(agent).get("labels").size(), "assisted mode must wait for 'Print all'");
        assertTrue(s.flipkart().dispatched.isEmpty());

        sPost(s, "/api/autolabel/print-all", Map.of()).andExpect(status().isOk());
        JsonNode labels = poll(agent).get("labels");
        assertEquals(1, labels.size());
        assertTrue(new String(Base64.getDecoder().decode(labels.get(0).get("pdfBase64").asText())).startsWith("%PDF"));
        assertTrue(s.flipkart().dispatched.isEmpty(), "never dispatch before the print app reports success");
        assertEquals(0, poll(agent).get("labels").size(), "a label already handed out is not offered twice");

        report(agent, labels.get(0).get("id").asLong(), true);
        assertEquals("DISPATCHED", statusOf(s, "S1"));
        assertEquals(List.of("S1"), s.flipkart().dispatched);
    }

    @Test
    void fullAutoSendsLabelsToThePrintAppWithoutAnyClick() throws Exception {
        Seller s = seller();
        configure(s);
        Map<String, String> creds = newAgent(s);
        s.flipkart().add("S1", "SKU_A", false, null);
        s.flipkart().add("S2", "SKU_A", false, null);
        setMode(s, "FULL");
        checkNow(s);
        JsonNode labels = poll(agentToken(creds)).get("labels");
        assertEquals(2, labels.size());
        assertTrue(s.flipkart().dispatched.isEmpty());
    }

    @Test
    void manualDispatchChoiceKeepsPrintedLabelsUntilTheSellerMarksThemReady() throws Exception {
        Seller s = seller();
        configure(s);
        Map<String, String> creds = newAgent(s);
        sPut(s, "/api/autolabel/settings", Map.of("dispatchWhen", "MANUAL")).andExpect(status().isOk());
        s.flipkart().add("S1", "SKU_A", false, null);
        setMode(s, "FULL");
        checkNow(s);
        String agent = agentToken(creds);
        report(agent, poll(agent).get("labels").get(0).get("id").asLong(), true);
        assertEquals("PRINTED", statusOf(s, "S1"));
        assertTrue(s.flipkart().dispatched.isEmpty());
        sPost(s, "/api/autolabel/jobs/" + jobId(s, "S1") + "/mark-ready", Map.of()).andExpect(status().isOk());
        assertEquals("DISPATCHED", statusOf(s, "S1"));
    }

    @Test
    void aFailedPrintIsRetriedThenStopsAndNothingIsDispatched() throws Exception {
        Seller s = seller();
        configure(s);
        Map<String, String> creds = newAgent(s);
        s.flipkart().add("S1", "SKU_A", false, null);
        setMode(s, "FULL");
        checkNow(s);
        String agent = agentToken(creds);
        for (int i = 0; i < AgentController.MAX_PRINT_ATTEMPTS; i++) {
            JsonNode l = poll(agent).get("labels");
            assertEquals(1, l.size(), "attempt " + (i + 1));
            report(agent, l.get(0).get("id").asLong(), false);
        }
        assertEquals("FAILED", statusOf(s, "S1"));
        assertEquals(0, poll(agent).get("labels").size());
        assertTrue(s.flipkart().dispatched.isEmpty());
        sPost(s, "/api/autolabel/jobs/" + jobId(s, "S1") + "/reprint", Map.of()).andExpect(status().isOk());
        assertEquals(1, poll(agent).get("labels").size(), "Reprint puts it back in the queue");
    }

    @Test
    void reprintingADispatchedLabelDoesNotAskFlipkartToDispatchAgain() throws Exception {
        Seller s = seller();
        configure(s);
        Map<String, String> creds = newAgent(s);
        s.flipkart().add("S1", "SKU_A", false, null);
        setMode(s, "FULL");
        checkNow(s);
        String agent = agentToken(creds);
        report(agent, poll(agent).get("labels").get(0).get("id").asLong(), true);
        assertEquals("DISPATCHED", statusOf(s, "S1"));
        assertEquals(1, s.flipkart().dispatched.size());

        sPost(s, "/api/autolabel/jobs/" + jobId(s, "S1") + "/reprint", Map.of()).andExpect(status().isOk());
        JsonNode again = poll(agent).get("labels");
        assertEquals(1, again.size(), "the reprint reaches the print app");
        report(agent, again.get(0).get("id").asLong(), true);
        assertEquals("DISPATCHED", statusOf(s, "S1"), "back to ready to dispatch, not stuck as printed");
        assertEquals(1, s.flipkart().dispatched.size(), "Flipkart is not asked to dispatch a second time");
    }

    @Test
    void oldFinishedLabelsAreClearedButTheHistoryAndUnprintedLabelsStay() throws Exception {
        Seller s = seller();
        configure(s);
        Map<String, String> creds = newAgent(s);
        s.flipkart().add("OLD", "SKU_A", false, null);
        s.flipkart().add("WAITING", "SKU_A", false, null);
        sPut(s, "/api/autolabel/settings", Map.of("dispatchWhen", "MANUAL")).andExpect(status().isOk());
        setMode(s, "ASSISTED");
        checkNow(s);
        sPost(s, "/api/autolabel/print-all", Map.of()).andExpect(status().isOk());
        String agent = agentToken(creds);
        JsonNode labels = poll(agent).get("labels");
        for (JsonNode l : labels) if ("OLD".equals(l.get("shipmentId").asText())) report(agent, l.get("id").asLong(), true);
        long oldId = jobId(s, "OLD");
        long waitingId = jobId(s, "WAITING");
        assertEquals("PRINTED", statusOf(s, "OLD"));

        assertEquals(0, jobsRepo.clearOldLabels(java.time.Instant.now().minusSeconds(7 * 86400)), "nothing is old yet");
        jobsRepo.clearOldLabels(java.time.Instant.now().plusSeconds(60)); // pretend a week passed
        assertNull(jobsRepo.findById(oldId).orElseThrow().getPdf(), "a finished label's PDF is freed");
        assertNotNull(jobsRepo.findById(waitingId).orElseThrow().getPdf(), "a label still waiting to print is kept");
        assertEquals("PRINTED", statusOf(s, "OLD"), "the history row stays");
        sPost(s, "/api/autolabel/jobs/" + oldId + "/reprint", Map.of()).andExpect(status().isBadRequest());
    }

    @Test
    void shipmentsThePackerAlreadyPackedByHandAreNeverTouched() throws Exception {
        Seller s = seller();
        configure(s);
        newAgent(s);
        s.flipkart().add("MANUAL1", "SKU_A", false, null);
        s.flipkart().state.put("MANUAL1", "PACKED"); // the seller packed it in Flipkart's own screen
        setMode(s, "FULL");
        checkNow(s);
        assertTrue(s.flipkart().labelsDownloaded.isEmpty());
        assertNull(statusOf(s, "MANUAL1"));
    }

    @Test
    void notYetDueShipmentsAreSkippedAndTheDailyLimitIsRespected() throws Exception {
        Seller s = seller();
        configure(s);
        newAgent(s);
        String future = OffsetDateTime.now().plusDays(2).toString();
        s.flipkart().add("LATER", "SKU_A", false, future);
        s.flipkart().add("A", "SKU_A", false, null);
        s.flipkart().add("B", "SKU_A", false, null);
        s.flipkart().add("C", "SKU_A", false, null);
        sPut(s, "/api/autolabel/settings", Map.of("stopAfterOrders", 2)).andExpect(status().isOk());
        setMode(s, "ASSISTED");
        checkNow(s);
        assertEquals(2, s.flipkart().packed.size(), "stops after the daily limit");
        assertFalse(s.flipkart().packed.contains("LATER"));
        checkNow(s);
        assertEquals(2, s.flipkart().packed.size(), "limit holds on the next run the same day");
    }

    @Test
    void realPackingCannotBeSwitchedOnUntilTheSetupIsComplete() throws Exception {
        String n = Long.toString(System.nanoTime());
        Seller notConnected = new Seller("n" + n + "@example.com", "Bearer " + jwt.generateToken(accounts.signInWithGoogle("n" + n + "@example.com", "sub-n" + n, "N", null).getEmail(),
                List.of(new SimpleGrantedAuthority("ROLE_SELLER"))), "x", null);
        sPut(notConnected, "/api/autolabel/settings", Map.of("mode", "ASSISTED", "enabled", true)).andExpect(status().isBadRequest());

        Seller s = seller();
        sPut(s, "/api/autolabel/settings", Map.of("mode", "ASSISTED", "enabled", true)).andExpect(status().isBadRequest()); // no location / box / gst / print app
        configure(s);
        sPut(s, "/api/autolabel/settings", Map.of("mode", "FULL", "enabled", true)).andExpect(status().isBadRequest()); // no print app yet
        newAgent(s);
        sPut(s, "/api/autolabel/settings", Map.of("mode", "FULL", "enabled", true)).andExpect(status().isOk());
    }

    @Test
    void settingsValuesAreValidated() throws Exception {
        Seller s = seller();
        sPut(s, "/api/autolabel/settings", Map.of("intervalMinutes", 0)).andExpect(status().isBadRequest());
        sPut(s, "/api/autolabel/settings", Map.of("batchSize", 500)).andExpect(status().isBadRequest());
        sPut(s, "/api/autolabel/settings", Map.of("defGst", 95)).andExpect(status().isBadRequest());
        sPut(s, "/api/autolabel/settings", Map.of("defLength", -3)).andExpect(status().isBadRequest());
        sPut(s, "/api/autolabel/settings", Map.of("windowStart", "9am")).andExpect(status().isBadRequest());
        sPut(s, "/api/autolabel/settings", Map.of("alertEmail", "nope")).andExpect(status().isBadRequest());
        sPut(s, "/api/autolabel/settings", Map.of("intervalMinutes", 5, "alertEmail", "ravi@example.com")).andExpect(status().isOk());
    }

    @Test
    void workingHoursDecideWhetherAScheduledRunHappens() {
        LabelSettings st = new LabelSettings();
        st.setAllDay(false);
        st.setWindowStart("09:00");
        st.setWindowEnd("19:00");
        assertTrue(LabelEngine.inWindow(st, java.time.LocalTime.of(10, 0)));
        assertFalse(LabelEngine.inWindow(st, java.time.LocalTime.of(20, 0)));
        assertFalse(LabelEngine.inWindow(st, java.time.LocalTime.of(8, 59)));
        st.setAllDay(true);
        assertTrue(LabelEngine.inWindow(st, java.time.LocalTime.of(3, 0)));
        st.setAllDay(false);
        st.setWindowStart("22:00");
        st.setWindowEnd("06:00");
        assertTrue(LabelEngine.inWindow(st, java.time.LocalTime.of(23, 30)));
        assertTrue(LabelEngine.inWindow(st, java.time.LocalTime.of(5, 0)));
        assertFalse(LabelEngine.inWindow(st, java.time.LocalTime.of(12, 0)));
    }

    // ------------------------------------------------------------------ products CSV

    @Test
    void csvImportSavesGoodRowsAndReportsBadOnes() throws Exception {
        Seller s = seller();
        String csv = "sku,length_cm,breadth_cm,height_cm,weight_kg,gst_percent,hold_by_hand\nA1,10,10,5,0.3,12,no\nA2,x,10,5,0.3,12,no\nA3,,,,,18,yes\n";
        JsonNode r = readJson(mvc.perform(multipart("/api/autolabel/products/import").file(new MockMultipartFile("file", "p.csv", "text/csv", csv.getBytes()))
                .header("Authorization", s.bearer())).andExpect(status().isOk()));
        assertEquals(2, r.get("saved").asInt());
        assertEquals(1, r.get("problems").size());
        JsonNode products = sGet(s, "/api/autolabel/products");
        boolean heldA3 = false;
        for (JsonNode p : products) if ("A3".equals(p.get("sku").asText())) heldA3 = "HELD".equals(p.get("status").asText());
        assertTrue(heldA3);
        mvc.perform(get("/api/autolabel/products/template").header("Authorization", s.bearer())).andExpect(status().isOk());
    }

    // ------------------------------------------------------------------ the print app's sign-in

    @Test
    void thePrintAppsSignInIsStrict() throws Exception {
        Seller s = seller();
        Map<String, String> creds = newAgent(s);
        mvc.perform(post("/api/agent/token").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(Map.of("clientId", creds.get("clientId"), "clientSecret", "wrong"))))
                .andExpect(status().isUnauthorized());
        mvc.perform(post("/api/agent/poll")).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/agent/config")).andExpect(status().isUnauthorized());

        // a seller's web login is not a print-app token, and a print-app token is not a seller login
        mvc.perform(get("/api/agent/config").header("Authorization", s.bearer())).andExpect(status().isUnauthorized());
        String agent = agentToken(creds);
        mvc.perform(get("/api/autolabel/settings").header("Authorization", agent)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/pnl/costs").header("Authorization", agent)).andExpect(status().isUnauthorized());
        mvc.perform(get("/api/agent/config").header("Authorization", agent)).andExpect(status().isOk());
    }

    @Test
    void removingAPrintAppStopsItAtOnceAndWrongGuessesAreSlowedDown() throws Exception {
        Seller s = seller();
        JsonNode created = readJson(sPost(s, "/api/autolabel/agents", Map.of("name", "PC")).andExpect(status().isOk()));
        Map<String, String> creds = Map.of("clientId", created.get("clientId").asText(), "clientSecret", created.get("clientSecret").asText());
        String agent = agentToken(creds);
        mvc.perform(delete("/api/autolabel/agents/" + created.get("id").asLong()).header("Authorization", s.bearer())).andExpect(status().isOk());
        mvc.perform(post("/api/agent/poll").header("Authorization", agent)).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/agent/token").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(creds))).andExpect(status().isUnauthorized());

        Map<String, String> other = newAgent(s);
        for (int i = 0; i < 5; i++) {
            mvc.perform(post("/api/agent/token").contentType(MediaType.APPLICATION_JSON)
                    .content(json.writeValueAsString(Map.of("clientId", other.get("clientId"), "clientSecret", "guess" + i)))).andExpect(status().isUnauthorized());
        }
        mvc.perform(post("/api/agent/token").contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(other))).andExpect(status().isTooManyRequests());
    }

    @Test
    void theSecretIsShownOnlyOnceAndOnlyItsHashIsKept() throws Exception {
        Seller s = seller();
        Map<String, String> creds = newAgent(s);
        for (JsonNode a : sGet(s, "/api/autolabel/agents")) assertFalse(a.toString().contains(creds.get("clientSecret")));
        LabelAgent stored = new ArrayList<>(agentsOf(s)).get(0);
        assertNotEquals(creds.get("clientSecret"), stored.getSecretHash());
        assertEquals(SecretBox.sha256Hex(creds.get("clientSecret")), stored.getSecretHash());
    }

    @Autowired LabelAgentRepo agentsRepo;

    List<LabelAgent> agentsOf(Seller s) throws Exception {
        long id = settingsRepo.findAll().stream().filter(x -> s.appId().equals(x.getFlipkartAppId())).findFirst().orElseThrow().getAccountId();
        return agentsRepo.findByAccountIdOrderByCreatedAtDesc(id);
    }

    @Test
    void aLateHeartbeatCannotUndoRemovingAPrintAppAndARunNeverOverwritesTheSellersEdits() throws Exception {
        Seller s = seller();
        JsonNode a = readJson(sPost(s, "/api/autolabel/agents", Map.of("name", "PC")).andExpect(status().isOk()));
        long agentId = a.get("id").asLong();
        mvc.perform(delete("/api/autolabel/agents/" + agentId).header("Authorization", s.bearer())).andExpect(status().isOk());
        agentsRepo.recordSeen(agentId, java.time.Instant.now(), "PC", "1.0", "TSC"); // a heartbeat that was already in flight
        assertTrue(agentsRepo.findById(agentId).orElseThrow().isRevoked(), "a late heartbeat must not bring a removed app back");

        long acct = settingsRepo.findAll().stream().filter(x -> s.appId().equals(x.getFlipkartAppId())).findFirst().orElseThrow().getAccountId();
        LabelSettings stale = settingsRepo.findByAccountId(acct).orElseThrow(); // what a run read when it started
        sPut(s, "/api/autolabel/settings", Map.of("intervalMinutes", 30)).andExpect(status().isOk()); // the seller edits meanwhile
        settingsRepo.recordRun(acct, java.time.Instant.now(), "Packed 1", java.time.Instant.now().plusSeconds(60));
        LabelSettings after = settingsRepo.findByAccountId(acct).orElseThrow();
        assertEquals(30, after.getIntervalMinutes(), "the run's bookkeeping must not undo the seller's change");
        assertEquals("Packed 1", after.getLastRunMessage());
        assertNotEquals(30, stale.getIntervalMinutes());
    }

    // ------------------------------------------------------------------ test label

    @Test
    void aTestLabelGoesToThePrintAppAndIsNotKept() throws Exception {
        Seller s = seller();
        sPost(s, "/api/autolabel/test-label", Map.of()).andExpect(status().isBadRequest()); // print app not online yet
        Map<String, String> creds = newAgent(s);
        String agent = agentToken(creds);
        poll(agent); // the app announces itself
        JsonNode t = readJson(sPost(s, "/api/autolabel/test-label", Map.of()).andExpect(status().isOk()));
        JsonNode labels = poll(agent).get("labels");
        assertEquals(1, labels.size());
        assertEquals("TEST", labels.get(0).get("kind").asText());
        report(agent, labels.get(0).get("id").asLong(), true);
        assertEquals("PRINTED", sGet(s, "/api/autolabel/test-label/" + t.get("jobId").asLong()).get("status").asText());
        assertTrue(s.flipkart().packed.isEmpty() && s.flipkart().dispatched.isEmpty());
        sPost(s, "/api/autolabel/test-label/confirm", Map.of("ok", true)).andExpect(status().isOk());
        assertTrue(sGet(s, "/api/autolabel/settings").get("testPrintOk").asBoolean());
    }

    // ------------------------------------------------------------------ seller isolation

    @Test
    void oneSellerNeverSeesOrTouchesAnotherSellersLabels() throws Exception {
        Seller a = seller();
        Seller b = seller();
        configure(a);
        Map<String, String> aCreds = newAgent(a);
        Map<String, String> bCreds = newAgent(b);
        a.flipkart().add("A1", "SKU_A", false, null);
        b.flipkart().add("B1", "SKU_B", false, null);
        setMode(a, "FULL");
        checkNow(a);
        long aJob = jobId(a, "A1");

        assertEquals(0, sGet(b, "/api/autolabel/dashboard").get("rows").size(), "B must not see A's shipments");
        mvc.perform(get("/api/autolabel/jobs/" + aJob + "/label").header("Authorization", b.bearer())).andExpect(status().isNotFound());
        sPost(b, "/api/autolabel/jobs/" + aJob + "/reprint", Map.of()).andExpect(status().isNotFound());
        sPost(b, "/api/autolabel/jobs/" + aJob + "/mark-ready", Map.of()).andExpect(status().isBadRequest());

        String bAgent = agentToken(bCreds);
        assertEquals(0, poll(bAgent).get("labels").size(), "B's print app must not be handed A's label");
        mvc.perform(post("/api/agent/labels/" + aJob + "/result").header("Authorization", bAgent).contentType(MediaType.APPLICATION_JSON).content("{\"ok\":true}"))
                .andExpect(status().isNotFound());
        assertTrue(a.flipkart().dispatched.isEmpty(), "B could not trigger a dispatch for A");

        String aAgent = agentToken(aCreds);
        assertEquals(1, poll(aAgent).get("labels").size());
        assertTrue(b.flipkart().packed.isEmpty());
    }

    @Test
    void aSellerCannotDeleteOrReadAnotherSellersProductsOrAgents() throws Exception {
        Seller a = seller();
        Seller b = seller();
        sPut(a, "/api/autolabel/products", Map.of("sku", "ONLY_A", "length", 1, "breadth", 1, "height", 1, "weightKg", 1, "gst", 5)).andExpect(status().isOk());
        for (JsonNode p : sGet(b, "/api/autolabel/products")) assertNotEquals("ONLY_A", p.get("sku").asText());
        mvc.perform(delete("/api/autolabel/products").param("sku", "ONLY_A").header("Authorization", b.bearer())).andExpect(status().isOk());
        boolean stillThere = false;
        for (JsonNode p : sGet(a, "/api/autolabel/products")) stillThere |= "ONLY_A".equals(p.get("sku").asText());
        assertTrue(stillThere, "B's delete must not remove A's product");

        JsonNode aAgent = readJson(sPost(a, "/api/autolabel/agents", Map.of("name", "A-PC")).andExpect(status().isOk()));
        mvc.perform(delete("/api/autolabel/agents/" + aAgent.get("id").asLong()).header("Authorization", b.bearer())).andExpect(status().isNotFound());
        assertEquals(1, sGet(a, "/api/autolabel/agents").size());
        assertEquals(0, sGet(b, "/api/autolabel/agents").size());
    }

    @Test
    void anonymousAndStaffOnlyRolesAreRefused() throws Exception {
        mvc.perform(get("/api/autolabel/settings")).andExpect(status().isUnauthorized());
        String ops = "Bearer " + jwt.generateToken("gm", List.of(new SimpleGrantedAuthority("ROLE_OPERATION_MANAGER")));
        mvc.perform(get("/api/autolabel/settings").header("Authorization", ops)).andExpect(status().isForbidden());
    }

    // ------------------------------------------------------------------ secret storage

    @Test
    void secretBoxRoundTripsAndRefusesTheBuiltInKeyOnTheCloud() {
        org.springframework.mock.env.MockEnvironment local = new org.springframework.mock.env.MockEnvironment();
        SecretBox real = new SecretBox("a-long-random-server-key-value", local);
        String enc = real.encrypt("my-flipkart-secret");
        assertNotEquals("my-flipkart-secret", enc);
        assertEquals("my-flipkart-secret", real.decrypt(enc));
        assertNotEquals(enc, real.encrypt("my-flipkart-secret"), "a fresh random IV every time");
        assertThrows(IllegalStateException.class, () -> new SecretBox("another-key-another-key-xx", local).decrypt(enc));

        org.springframework.mock.env.MockEnvironment cloud = new org.springframework.mock.env.MockEnvironment();
        cloud.setActiveProfiles("cloud");
        assertThrows(IllegalStateException.class, () -> new SecretBox("", cloud).encrypt("x"));
        assertEquals("x", new SecretBox("a-long-random-server-key-value", cloud).decrypt(new SecretBox("a-long-random-server-key-value", cloud).encrypt("x")));
    }
}
