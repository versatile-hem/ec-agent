package com.ek.app.autolabel;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.ek.app.flipkart.fulfillment.domain.FlipkartShipmentClient;
import com.ek.app.flipkart.fulfillment.dto.ShipmentInfo;

import lombok.RequiredArgsConstructor;

/** What the seller does on screen: connect Flipkart, set box sizes, register a print app, pick a mode, watch the labels. */
@Service
@RequiredArgsConstructor
public class LabelService {

    /** The print app is "online" when it has asked for work within this time. */
    static final long ONLINE_SECONDS = 90;
    private static final SecureRandom RANDOM = new SecureRandom();

    private final LabelSettingsRepo settingsRepo;
    private final LabelProductRepo productsRepo;
    private final LabelAgentRepo agentsRepo;
    private final LabelJobRepo jobs;
    private final SecretBox box;
    private final FlipkartClients clients;
    private final LabelEngine engine;

    // ------------------------------------------------------------------ settings

    public LabelSettings settings(Long acct) {
        return settingsRepo.findByAccountId(acct).orElseGet(() -> {
            LabelSettings s = new LabelSettings();
            s.setAccountId(acct);
            s.setUpdatedAt(Instant.now());
            return settingsRepo.save(s);
        });
    }

    /** The settings as the screen sees them. The Flipkart secret is never included, only whether one is stored. */
    public Map<String, Object> view(Long acct) {
        LabelSettings s = settings(acct);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("connected", s.isFlipkartConnected());
        m.put("appId", s.getFlipkartAppId());
        m.put("hasSecret", s.getFlipkartAppSecretEnc() != null);
        m.put("locationId", s.getLocationId());
        m.put("locationName", s.getLocationName());
        m.put("defLength", s.getDefLength());
        m.put("defBreadth", s.getDefBreadth());
        m.put("defHeight", s.getDefHeight());
        m.put("defWeightKg", s.getDefWeightKg());
        m.put("defGst", s.getDefGst());
        m.put("printerName", s.getPrinterName());
        m.put("labelWidthMm", s.getLabelWidthMm());
        m.put("labelHeightMm", s.getLabelHeightMm());
        m.put("testPrintOk", s.isTestPrintOk());
        m.put("mode", s.getMode());
        m.put("enabled", s.isEnabled());
        m.put("paused", s.isPaused());
        m.put("intervalMinutes", s.getIntervalMinutes());
        m.put("gapSeconds", s.getGapSeconds());
        m.put("batchSize", s.getBatchSize());
        m.put("allDay", s.isAllDay());
        m.put("windowStart", s.getWindowStart());
        m.put("windowEnd", s.getWindowEnd());
        m.put("stopAfterOrders", s.getStopAfterOrders());
        m.put("dispatchWhen", s.getDispatchWhen());
        m.put("alertEmail", s.getAlertEmail());
        m.put("dailySummary", s.isDailySummary());
        m.put("testStartedAt", s.getTestStartedAt());
        m.put("lastRunAt", s.getLastRunAt());
        m.put("nextRunAt", s.getNextRunAt());
        m.put("lastRunMessage", s.getLastRunMessage());
        m.put("agentOnline", agents(acct).stream().anyMatch(a -> Boolean.TRUE.equals(a.get("online"))));
        m.put("agentCount", agents(acct).size());
        return m;
    }

    /** Checks the Flipkart application id and secret by asking Flipkart for a token and the waiting orders; saves them if good. */
    public Map<String, Object> connect(Long acct, String appId, String appSecret) {
        if (appId == null || appId.isBlank() || appSecret == null || appSecret.isBlank()) {
            throw bad("Enter both the Application ID and the Application secret");
        }
        FlipkartShipmentClient client = clients.forCredentials(appId.trim(), appSecret.trim());
        List<ShipmentInfo> waiting;
        try {
            waiting = client.searchPreDispatch("APPROVED", 20);
        } catch (RuntimeException e) {
            String why = e instanceof ResponseStatusException r && r.getReason() != null ? r.getReason() : e.getMessage();
            throw bad("Flipkart did not accept these. Check the Application ID and secret in Seller Hub > Manage Profile > Developer Access. (" + trim(why, 160) + ")");
        }
        Set<String> locations = new LinkedHashSet<>();
        waiting.forEach(w -> {
            if (w.locationId() != null) {
                locations.add(w.locationId());
            }
        });
        LabelSettings s = settings(acct);
        s.setFlipkartAppId(appId.trim());
        s.setFlipkartAppSecretEnc(box.encrypt(appSecret.trim()));
        s.setFlipkartConnected(true);
        if (s.getLocationId() == null && locations.size() == 1) {
            s.setLocationId(locations.iterator().next());
            s.setLocationName(s.getLocationId());
        }
        touch(s);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("connected", true);
        out.put("newOrders", waiting.size());
        out.put("locations", new ArrayList<>(locations));
        out.put("locationId", s.getLocationId());
        return out;
    }

    public void disconnect(Long acct) {
        LabelSettings s = settings(acct);
        s.setFlipkartAppId(null);
        s.setFlipkartAppSecretEnc(null);
        s.setFlipkartConnected(false);
        s.setEnabled(false);
        s.setMode(LabelSettings.TEST);
        touch(s);
    }

    /** Applies the fields the screen sent. Anything not sent is left as it is. */
    public Map<String, Object> update(Long acct, Map<String, Object> in) {
        LabelSettings s = settings(acct);
        if (in.containsKey("locationId")) {
            s.setLocationId(str(in.get("locationId")));
            s.setLocationName(s.getLocationId());
        }
        if (in.containsKey("defLength")) s.setDefLength(num(in.get("defLength"), "Length"));
        if (in.containsKey("defBreadth")) s.setDefBreadth(num(in.get("defBreadth"), "Breadth"));
        if (in.containsKey("defHeight")) s.setDefHeight(num(in.get("defHeight"), "Height"));
        if (in.containsKey("defWeightKg")) s.setDefWeightKg(num(in.get("defWeightKg"), "Weight"));
        if (in.containsKey("defGst")) {
            BigDecimal g = num(in.get("defGst"), "GST");
            if (g != null && (g.signum() < 0 || g.compareTo(BigDecimal.valueOf(40)) > 0)) throw bad("GST % must be between 0 and 40");
            s.setDefGst(g);
        }
        if (in.containsKey("printerName")) s.setPrinterName(str(in.get("printerName")));
        if (in.containsKey("labelWidthMm")) s.setLabelWidthMm(intIn(in.get("labelWidthMm"), 30, 300, "Label width"));
        if (in.containsKey("labelHeightMm")) s.setLabelHeightMm(intIn(in.get("labelHeightMm"), 30, 400, "Label height"));
        if (in.containsKey("intervalMinutes")) s.setIntervalMinutes(intIn(in.get("intervalMinutes"), 1, 240, "Run every"));
        if (in.containsKey("gapSeconds")) s.setGapSeconds(intIn(in.get("gapSeconds"), 0, 10, "Gap between orders"));
        if (in.containsKey("batchSize")) s.setBatchSize(intIn(in.get("batchSize"), 1, 20, "Orders at a time"));
        if (in.containsKey("allDay")) s.setAllDay(Boolean.TRUE.equals(in.get("allDay")));
        if (in.containsKey("windowStart")) s.setWindowStart(clock(in.get("windowStart")));
        if (in.containsKey("windowEnd")) s.setWindowEnd(clock(in.get("windowEnd")));
        if (in.containsKey("stopAfterOrders")) {
            Object v = in.get("stopAfterOrders");
            s.setStopAfterOrders(v == null || v.toString().isBlank() ? null : intIn(v, 1, 5000, "Daily order limit"));
        }
        if (in.containsKey("dispatchWhen")) {
            String d = str(in.get("dispatchWhen"));
            if (!LabelSettings.DISPATCH_AFTER_PRINT.equals(d) && !LabelSettings.DISPATCH_MANUAL.equals(d)) throw bad("Unknown dispatch choice");
            s.setDispatchWhen(d);
        }
        if (in.containsKey("alertEmail")) {
            String e = str(in.get("alertEmail"));
            if (e != null && !e.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) throw bad("That alert email does not look right");
            s.setAlertEmail(e);
        }
        if (in.containsKey("dailySummary")) s.setDailySummary(Boolean.TRUE.equals(in.get("dailySummary")));
        if (in.containsKey("paused")) s.setPaused(Boolean.TRUE.equals(in.get("paused")));
        if (in.containsKey("mode") || in.containsKey("enabled")) {
            applyMode(s, in.containsKey("mode") ? str(in.get("mode")) : s.getMode(), in.containsKey("enabled") ? Boolean.TRUE.equals(in.get("enabled")) : s.isEnabled());
        }
        touch(s);
        return view(acct);
    }

    /** Moving from the safe test run to real packing needs a connected store and a pickup location. Full auto also needs a print app. */
    private void applyMode(LabelSettings s, String mode, boolean enabled) {
        if (!LabelSettings.TEST.equals(mode) && !LabelSettings.ASSISTED.equals(mode) && !LabelSettings.FULL.equals(mode)) {
            throw bad("Unknown mode");
        }
        boolean real = enabled && !LabelSettings.TEST.equals(mode);
        if (enabled && !s.isFlipkartConnected()) {
            throw bad("Connect Flipkart first");
        }
        if (real) {
            if (s.getLocationId() == null || s.getLocationId().isBlank()) {
                throw bad("Choose the pickup location to ship from");
            }
            if (!s.hasBoxDefault() && productsRepo.findByAccountIdOrderBySku(s.getAccountId()).isEmpty()) {
                throw bad("Set a default box size and weight, or add your products, before turning on real packing");
            }
            if (s.getDefGst() == null && productsRepo.findByAccountIdOrderBySku(s.getAccountId()).stream().noneMatch(p -> p.getGst() != null)) {
                throw bad("Set a default GST %, or add GST to your products, before turning on real packing");
            }
            if (agents(s.getAccountId()).isEmpty()) {
                throw bad("Install the print app first: labels are printed on your computer");
            }
        }
        if (enabled && s.getTestStartedAt() == null) {
            s.setTestStartedAt(Instant.now());
        }
        s.setMode(mode);
        s.setEnabled(enabled);
        s.setNextRunAt(null); // run soon
    }

    private void touch(LabelSettings s) {
        s.setConfigVersion(s.getConfigVersion() + 1);
        s.setUpdatedAt(Instant.now());
        settingsRepo.save(s);
    }

    // ------------------------------------------------------------------ products

    public List<Map<String, Object>> products(Long acct) {
        LabelSettings s = settings(acct);
        List<Map<String, Object>> out = new ArrayList<>();
        Set<String> seen = new LinkedHashSet<>();
        for (LabelProduct p : productsRepo.findByAccountIdOrderBySku(acct)) {
            seen.add(p.getSku());
            out.add(productView(p, s, true));
        }
        // SKUs from orders the seller has seen but not yet set up
        for (LabelJob j : jobs.findTop200ByAccountIdOrderByUpdatedAtDesc(acct)) {
            if (j.getSku() == null) continue;
            for (String sku : j.getSku().split(",\\s*")) {
                if (!sku.isBlank() && seen.add(sku)) {
                    LabelProduct p = new LabelProduct();
                    p.setSku(sku);
                    out.add(productView(p, s, false));
                }
            }
        }
        return out;
    }

    private Map<String, Object> productView(LabelProduct p, LabelSettings s, boolean saved) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("sku", p.getSku());
        m.put("length", p.getLength());
        m.put("breadth", p.getBreadth());
        m.put("height", p.getHeight());
        m.put("weightKg", p.getWeightKg());
        m.put("gst", p.getGst());
        m.put("hold", p.isHold());
        boolean ownBox = p.getLength() != null && p.getBreadth() != null && p.getHeight() != null && p.getWeightKg() != null;
        boolean boxOk = ownBox || s.hasBoxDefault();
        boolean gstOk = p.getGst() != null || s.getDefGst() != null;
        String status = p.isHold() ? "HELD" : !boxOk ? "NEEDS_BOX" : !gstOk ? "NEEDS_GST" : ownBox || p.getGst() != null ? "READY_CUSTOM" : "READY";
        m.put("status", status);
        m.put("saved", saved);
        return m;
    }

    public Map<String, Object> saveProduct(Long acct, Map<String, Object> in) {
        String sku = str(in.get("sku"));
        if (sku == null) throw bad("SKU is required");
        LabelProduct p = productsRepo.findByAccountIdAndSku(acct, sku).orElseGet(() -> {
            LabelProduct n = new LabelProduct();
            n.setAccountId(acct);
            n.setSku(sku);
            return n;
        });
        p.setLength(num(in.get("length"), "Length"));
        p.setBreadth(num(in.get("breadth"), "Breadth"));
        p.setHeight(num(in.get("height"), "Height"));
        p.setWeightKg(num(in.get("weightKg"), "Weight"));
        p.setGst(num(in.get("gst"), "GST"));
        p.setHold(Boolean.TRUE.equals(in.get("hold")));
        productsRepo.save(p);
        touch(settings(acct));
        return productView(p, settings(acct), true);
    }

    public void deleteProduct(Long acct, String sku) {
        productsRepo.findByAccountIdAndSku(acct, sku).ifPresent(productsRepo::delete);
        touch(settings(acct));
    }

    /** Header: sku,length_cm,breadth_cm,height_cm,weight_kg,gst_percent,hold_by_hand. @return how many rows were saved */
    public Map<String, Object> importCsv(Long acct, String csv) {
        int saved = 0;
        List<String> problems = new ArrayList<>();
        String[] lines = csv.replace("\r", "").split("\n");
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (line.isEmpty() || (i == 0 && line.toLowerCase().startsWith("sku"))) continue;
            String[] c = line.split(",", -1);
            try {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("sku", c[0].trim());
                m.put("length", cell(c, 1));
                m.put("breadth", cell(c, 2));
                m.put("height", cell(c, 3));
                m.put("weightKg", cell(c, 4));
                m.put("gst", cell(c, 5));
                m.put("hold", cell(c, 6) != null && cell(c, 6).toString().matches("(?i)y|yes|true|1"));
                saveProduct(acct, m);
                saved++;
            } catch (ResponseStatusException e) {
                problems.add("Row " + (i + 1) + ": " + e.getReason());
            }
        }
        return Map.of("saved", saved, "problems", problems);
    }

    public static String csvTemplate() {
        return "sku,length_cm,breadth_cm,height_cm,weight_kg,gst_percent,hold_by_hand\nEDLK_EBOOK_T1D1,20,15,5,0.4,12,no\nMY_FRAGILE_SKU,,,,,18,yes\n";
    }

    private static Object cell(String[] c, int i) {
        return i < c.length && !c[i].trim().isEmpty() ? c[i].trim() : null;
    }

    // ------------------------------------------------------------------ print apps

    public List<Map<String, Object>> agents(Long acct) {
        List<Map<String, Object>> out = new ArrayList<>();
        Instant now = Instant.now();
        for (LabelAgent a : agentsRepo.findByAccountIdOrderByCreatedAtDesc(acct)) {
            if (a.isRevoked()) continue;
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", a.getId());
            m.put("name", a.getName());
            m.put("clientId", a.getClientId());
            m.put("hostname", a.getHostname());
            m.put("version", a.getAgentVersion());
            m.put("lastSeenAt", a.getLastSeenAt());
            m.put("online", a.getLastSeenAt() != null && a.getLastSeenAt().isAfter(now.minusSeconds(ONLINE_SECONDS)));
            m.put("printers", a.getPrintersJson() == null ? List.of() : List.of(a.getPrintersJson().split("\n")));
            out.add(m);
        }
        return out;
    }

    /** Makes a new client id and secret. The secret is returned once here and only its hash is kept. */
    public Map<String, Object> createAgent(Long acct, String name) {
        long active = agentsRepo.findByAccountIdOrderByCreatedAtDesc(acct).stream().filter(a -> !a.isRevoked()).count();
        if (active >= 5) throw bad("You already have 5 print apps. Remove one first.");
        LabelAgent a = new LabelAgent();
        a.setAccountId(acct);
        a.setClientId("tq_" + token(9));
        String secret = "tqs_" + token(24);
        a.setSecretHash(SecretBox.sha256Hex(secret));
        a.setName(name == null || name.isBlank() ? "Print app" : trim(name.trim(), 100));
        a.setCreatedAt(Instant.now());
        agentsRepo.save(a);
        touch(settings(acct));
        return Map.of("id", a.getId(), "clientId", a.getClientId(), "clientSecret", secret, "name", a.getName());
    }

    public void revokeAgent(Long acct, Long id) {
        LabelAgent a = agentsRepo.findByIdAndAccountId(id, acct).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such print app"));
        a.setRevoked(true);
        agentsRepo.save(a);
    }

    /** Queues one test label for the print app to print. */
    public Map<String, Object> testLabel(Long acct) {
        LabelSettings s = settings(acct);
        if (agents(acct).stream().noneMatch(a -> Boolean.TRUE.equals(a.get("online")))) {
            throw bad("The print app is not online. Open it on your computer first.");
        }
        LabelJob j = new LabelJob();
        j.setAccountId(acct);
        j.setKind(LabelJob.KIND_TEST);
        j.setSku("Test label");
        j.setStatus(LabelJob.LABEL_READY);
        j.setPrintRequested(true);
        j.setPdf(testPdf(s.getLabelWidthMm(), s.getLabelHeightMm()));
        j.setCreatedAt(Instant.now());
        j.setUpdatedAt(Instant.now());
        jobs.save(j);
        return Map.of("jobId", j.getId());
    }

    public Map<String, Object> testLabelStatus(Long acct, Long id) {
        LabelJob j = jobs.findByIdAndAccountId(id, acct).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such test label"));
        return Map.of("status", j.getStatus(), "message", j.getMessage() == null ? "" : j.getMessage());
    }

    public void confirmTestPrint(Long acct, boolean ok) {
        LabelSettings s = settings(acct);
        s.setTestPrintOk(ok);
        touch(s);
    }

    static byte[] testPdf(int wMm, int hMm) {
        float w = wMm * 72f / 25.4f;
        float h = hMm * 72f / 25.4f;
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage(new PDRectangle(w, h));
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.setLineWidth(2);
                cs.addRect(8, 8, w - 16, h - 16);
                cs.stroke();
                cs.beginText();
                cs.setFont(PDType1Font.HELVETICA_BOLD, 20);
                cs.newLineAtOffset(20, h - 50);
                cs.showText("Tamqor test label");
                cs.endText();
                cs.beginText();
                cs.setFont(PDType1Font.HELVETICA, 12);
                cs.newLineAtOffset(20, h - 75);
                cs.showText("If you can read this and the box is");
                cs.newLineAtOffset(0, -16);
                cs.showText("straight, your printer is ready.");
                cs.newLineAtOffset(0, -16);
                cs.showText(LocalDate.now().toString());
                cs.endText();
            }
            doc.save(out);
            return out.toByteArray();
        } catch (java.io.IOException e) {
            throw new IllegalStateException("could not make the test label", e);
        }
    }

    // ------------------------------------------------------------------ the Dispatch & labels screen

    public Map<String, Object> dashboard(Long acct) {
        LabelSettings s = settings(acct);
        List<LabelJob> all = jobs.findTop200ByAccountIdOrderByUpdatedAtDesc(acct).stream()
                .filter(j -> LabelJob.KIND_SHIPMENT.equals(j.getKind())).toList();
        Map<String, Integer> counts = new LinkedHashMap<>();
        for (LabelJob j : all) counts.merge(j.getStatus(), 1, Integer::sum);
        List<Map<String, Object>> rows = new ArrayList<>();
        for (LabelJob j : all) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("id", j.getId());
            m.put("shipmentId", j.getShipmentId());
            m.put("sku", j.getSku());
            m.put("qty", j.getQty());
            m.put("dispatchBy", j.getDispatchBy());
            m.put("status", j.getStatus());
            m.put("message", j.getMessage());
            m.put("hasLabel", j.getPdf() != null);
            m.put("printRequested", j.isPrintRequested());
            m.put("updatedAt", j.getUpdatedAt());
            rows.add(m);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("settings", view(acct));
        out.put("counts", counts);
        out.put("rows", rows);
        out.put("printedToday", jobs.countPrintedSince(acct, LocalDate.now(LabelEngine.IST).atStartOfDay(LabelEngine.IST).toInstant()));
        return out;
    }

    public LabelEngine.Run checkNow(Long acct) {
        return engine.cycle(acct, true);
    }

    /** "Print all" in assisted mode: every finished label goes to the print app. */
    public int printAll(Long acct) {
        int n = 0;
        for (LabelJob j : jobs.findByAccountIdAndStatusIn(acct, List.of(LabelJob.LABEL_READY))) {
            if (!j.isPrintRequested() && j.getPdf() != null) {
                j.setPrintRequested(true);
                j.setUpdatedAt(Instant.now());
                jobs.save(j);
                n++;
            }
        }
        return n;
    }

    /** Print one label again (a jam, a wrong roll). Does not change anything at Flipkart. */
    public void reprint(Long acct, Long jobId) {
        LabelJob j = jobs.findByIdAndAccountId(jobId, acct).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such shipment"));
        if (j.getPdf() == null) {
            throw bad(LabelJob.PRINTED.equals(j.getStatus()) || LabelJob.DISPATCHED.equals(j.getStatus())
                    ? "This label was cleared after 7 days. Download it again from Flipkart Seller Hub."
                    : "This shipment has no label yet");
        }
        j.setStatus(LabelJob.LABEL_READY);
        j.setPrintRequested(true);
        j.setPrintAttempts(0);
        j.setMessage(null);
        j.setUpdatedAt(Instant.now());
        jobs.save(j);
    }

    public byte[] labelPdf(Long acct, Long jobId) {
        LabelJob j = jobs.findByIdAndAccountId(jobId, acct).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such shipment"));
        if (j.getPdf() == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "No label yet");
        return j.getPdf();
    }

    public boolean markReady(Long acct, Long jobId) {
        try {
            return engine.markReady(acct, jobId);
        } catch (IllegalStateException | java.util.NoSuchElementException e) {
            throw bad(e.getMessage() == null ? "Could not mark it ready to dispatch" : e.getMessage());
        }
    }

    // ------------------------------------------------------------------ small helpers

    static ResponseStatusException bad(String why) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, why);
    }

    private static String str(Object o) {
        return o == null || o.toString().isBlank() ? null : o.toString().trim();
    }

    private static BigDecimal num(Object o, String what) {
        if (o == null || o.toString().isBlank()) return null;
        try {
            BigDecimal v = new BigDecimal(o.toString().trim());
            if (v.signum() < 0) throw bad(what + " cannot be negative");
            if (v.compareTo(BigDecimal.valueOf(100000)) > 0) throw bad(what + " is too large");
            return v;
        } catch (NumberFormatException e) {
            throw bad(what + " must be a number");
        }
    }

    private static int intIn(Object o, int min, int max, String what) {
        try {
            int v = o instanceof Number n ? n.intValue() : Integer.parseInt(o.toString().trim());
            if (v < min || v > max) throw bad(what + " must be between " + min + " and " + max);
            return v;
        } catch (NumberFormatException | NullPointerException e) {
            throw bad(what + " must be a whole number");
        }
    }

    private static String clock(Object o) {
        String v = str(o);
        if (v == null) return null;
        try {
            return LocalTime.parse(v).toString().substring(0, 5);
        } catch (RuntimeException e) {
            throw bad("Time must look like 09:00");
        }
    }

    private static String token(int bytes) {
        byte[] b = new byte[bytes];
        RANDOM.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    private static String trim(String s, int n) {
        return s == null ? "" : s.length() <= n ? s : s.substring(0, n);
    }
}
