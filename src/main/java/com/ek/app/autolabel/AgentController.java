package com.ek.app.autolabel;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import lombok.RequiredArgsConstructor;

/**
 * What the print app on the seller's computer talks to. The app only ever calls out to Tamqor:
 * sign in, read its settings, ask whether there is a label to print, report whether it printed.
 * It never sees the seller's Flipkart credentials, and every call is limited to its own seller.
 */
@RestController
@RequestMapping("/api/agent")
@RequiredArgsConstructor
public class AgentController {

    /** A label handed to a print app but not reported back within this long is offered again. */
    static final long CLAIM_TIMEOUT_SECONDS = 300;
    static final int MAX_PRINT_ATTEMPTS = 3;

    private final AgentTokens tokens;
    private final LabelAgentRepo agents;
    private final LabelSettingsRepo settingsRepo;
    private final LabelJobRepo jobs;
    private final LabelEngine engine;

    @PostMapping("/token")
    public Map<String, Object> token(@RequestBody Map<String, String> body) {
        AgentTokens.Issued t = tokens.issue(body.get("clientId"), body.get("clientSecret"));
        return Map.of("accessToken", t.accessToken(), "expiresInSeconds", t.expiresInSeconds());
    }

    /** First call after sign-in: how often to ask, how many labels at a time, which printer and label size. */
    @GetMapping("/config")
    public Map<String, Object> config(@RequestHeader(value = "Authorization", required = false) String auth) {
        LabelAgent a = tokens.authenticate(auth);
        LabelSettings s = settingsRepo.findByAccountId(a.getAccountId()).orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Finish the setup on tamqor.com first"));
        seen(a, null, null, null, null);
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("configVersion", s.getConfigVersion());
        m.put("pollSeconds", 15);
        m.put("gapSeconds", s.getGapSeconds());
        m.put("batchSize", Math.min(Math.max(1, s.getBatchSize()), 20));
        m.put("printerName", s.getPrinterName());
        m.put("labelWidthMm", s.getLabelWidthMm());
        m.put("labelHeightMm", s.getLabelHeightMm());
        m.put("paused", s.isPaused());
        return m;
    }

    /** Is there anything to print? Returns the labels as bytes (base64), or an empty list. */
    @PostMapping("/poll")
    public Map<String, Object> poll(@RequestHeader(value = "Authorization", required = false) String auth, @RequestBody(required = false) Map<String, Object> body) {
        LabelAgent a = tokens.authenticate(auth);
        Map<String, Object> in = body == null ? Map.of() : body;
        @SuppressWarnings("unchecked")
        List<String> printers = in.get("printers") instanceof List<?> l ? l.stream().map(String::valueOf).limit(30).toList() : null;
        seen(a, str(in.get("hostname")), str(in.get("version")), str(in.get("name")), printers);

        LabelSettings s = settingsRepo.findByAccountId(a.getAccountId()).orElse(null);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("configVersion", s == null ? 0 : s.getConfigVersion());
        List<Map<String, Object>> labels = new ArrayList<>();
        if (s != null && !s.isPaused()) {
            int limit = Math.min(Math.max(1, s.getBatchSize()), 20);
            Instant stale = Instant.now().minusSeconds(CLAIM_TIMEOUT_SECONDS);
            for (LabelJob j : jobs.findPrintable(a.getAccountId(), stale)) {
                if (labels.size() >= limit) break;
                j.setStatus(LabelJob.PRINTING);
                j.setClaimedAt(Instant.now());
                jobs.save(j);
                Map<String, Object> l = new LinkedHashMap<>();
                l.put("id", j.getId());
                l.put("shipmentId", j.getShipmentId());
                l.put("kind", j.getKind());
                l.put("sku", j.getSku());
                l.put("pdfBase64", Base64.getEncoder().encodeToString(j.getPdf()));
                labels.add(l);
            }
        }
        out.put("labels", labels);
        return out;
    }

    /** The app tells us whether it printed a label. Printed shipments are then marked ready to dispatch (if the seller chose that). */
    @PostMapping("/labels/{id}/result")
    public Map<String, Object> result(@RequestHeader(value = "Authorization", required = false) String auth, @PathVariable Long id, @RequestBody Map<String, Object> body) {
        LabelAgent a = tokens.authenticate(auth);
        LabelJob j = jobs.findByIdAndAccountId(id, a.getAccountId()).orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such label"));
        boolean ok = Boolean.TRUE.equals(body.get("ok"));
        if (LabelJob.PRINTED.equals(j.getStatus()) || LabelJob.DISPATCHED.equals(j.getStatus())) {
            return Map.of("status", j.getStatus()); // repeated report: nothing more to do
        }
        j.setUpdatedAt(Instant.now());
        if (ok) {
            // a reprint of a shipment already marked ready to dispatch goes straight back to that state: Flipkart is not asked again
            boolean alreadyDispatched = LabelJob.KIND_SHIPMENT.equals(j.getKind()) && j.getDispatchedAt() != null;
            j.setStatus(alreadyDispatched ? LabelJob.DISPATCHED : LabelJob.PRINTED);
            j.setPrintedAt(Instant.now());
            j.setMessage(null);
            if (LabelJob.KIND_TEST.equals(j.getKind())) {
                j.setPdf(null); // a test label is not kept
            }
            jobs.save(j);
            if (LabelJob.KIND_SHIPMENT.equals(j.getKind()) && !alreadyDispatched) {
                engine.dispatchPrinted(a.getAccountId());
            }
        } else {
            j.setPrintAttempts(j.getPrintAttempts() + 1);
            String why = str(body.get("error"));
            j.setMessage("Printing failed" + (why == null ? "" : ": " + why.substring(0, Math.min(why.length(), 200))));
            // a few more tries, then it waits for the seller (Reprint)
            j.setStatus(j.getPrintAttempts() >= MAX_PRINT_ATTEMPTS ? LabelJob.FAILED : LabelJob.LABEL_READY);
            jobs.save(j);
        }
        return Map.of("status", j.getStatus());
    }

    private void seen(LabelAgent a, String hostname, String version, String name, List<String> printers) {
        agents.recordSeen(a.getId(), Instant.now(), cut(hostname, 120), cut(version, 40), printers == null ? null : String.join("\n", printers));
    }

    private static String cut(String s, int n) {
        return s == null ? null : s.substring(0, Math.min(s.length(), n));
    }

    private static String str(Object o) {
        return o == null || o.toString().isBlank() ? null : o.toString().trim();
    }
}
