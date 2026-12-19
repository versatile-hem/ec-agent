package com.ek.app.autolabel;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.ek.app.flipkart.fulfillment.domain.FlipkartApiException;
import com.ek.app.flipkart.fulfillment.domain.FlipkartShipmentClient;
import com.ek.app.flipkart.fulfillment.dto.OperationResult;
import com.ek.app.flipkart.fulfillment.dto.PackRequest;
import com.ek.app.flipkart.fulfillment.dto.ShipmentInfo;
import com.ek.app.service.NotificationService;

import lombok.extern.slf4j.Slf4j;

/**
 * The server side of Flipkart auto-labels, for one seller at a time: find shipments, pack them, fetch their labels
 * and (when the print app has printed them) mark them ready to dispatch. Printing is NOT done here: a finished label
 * is stored as a job and the seller's print app collects it.
 *
 * <p>Three modes: TEST only looks and records what it would do (nothing changes at Flipkart), ASSISTED packs and
 * prepares labels but waits for the seller to press Print, FULL also sends every label to the printer by itself.
 * Flipkart's own shipment state stays the source of truth, so a failed step is retried on the next run.
 */
@Service
@Slf4j
public class LabelEngine {

    static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final int SCAN_LIMIT = 100;
    private static final int PACKED_LIMIT = 20;
    private static final int MAX_FAILURES_PER_RUN = 5;
    private static final int MAX_GAP_SECONDS = 10;
    private static final Set<String> LIVE = Set.of(LabelJob.LABEL_READY, LabelJob.PRINTING, LabelJob.PRINTED, LabelJob.DISPATCHED);

    private final LabelSettingsRepo settingsRepo;
    private final LabelProductRepo productsRepo;
    private final LabelJobRepo jobs;
    private final FlipkartClients clients;
    private final NotificationService mail;
    private final int labelAttempts;
    private final long labelRetryDelayMs;
    private final Set<Long> running = ConcurrentHashMap.newKeySet();

    @Autowired
    public LabelEngine(LabelSettingsRepo settingsRepo, LabelProductRepo productsRepo, LabelJobRepo jobs, FlipkartClients clients,
                       NotificationService mail,
                       @Value("${autolabel.label-attempts:8}") int labelAttempts,
                       @Value("${autolabel.label-retry-delay-ms:3000}") long labelRetryDelayMs) {
        this.settingsRepo = settingsRepo;
        this.productsRepo = productsRepo;
        this.jobs = jobs;
        this.clients = clients;
        this.mail = mail;
        this.labelAttempts = Math.max(1, labelAttempts);
        this.labelRetryDelayMs = Math.max(0, labelRetryDelayMs);
    }

    /** What one run did, in numbers, plus a one-line message for the screen. */
    public record Run(boolean ran, int found, int packed, int labelsReady, int failed, String message) {
        static Run skipped(String why) {
            return new Run(false, 0, 0, 0, 0, why);
        }
    }

    // ------------------------------------------------------------------ rules that decide whether to run

    /** Inside the seller's working hours (or all day)? */
    static boolean inWindow(LabelSettings s, LocalTime now) {
        if (s.isAllDay() || s.getWindowStart() == null || s.getWindowEnd() == null) {
            return true;
        }
        LocalTime from = LocalTime.parse(s.getWindowStart());
        LocalTime to = LocalTime.parse(s.getWindowEnd());
        return from.isBefore(to) ? !now.isBefore(from) && now.isBefore(to) : !now.isBefore(from) || now.isBefore(to);
    }

    // ------------------------------------------------------------------ one run

    /** A scheduled run respects on/off, pause and working hours. A manual run ("Check now") does not. */
    public Run cycle(Long accountId, boolean manual) {
        LabelSettings st = settingsRepo.findByAccountId(accountId).orElse(null);
        if (st == null || !st.isFlipkartConnected()) {
            return Run.skipped("Flipkart is not connected yet");
        }
        if (!manual) {
            if (!st.isEnabled()) {
                return Run.skipped("Auto-labels are off");
            }
            if (st.isPaused()) {
                return Run.skipped("Paused");
            }
            if (!inWindow(st, java.time.LocalTime.now(IST))) {
                return Run.skipped("Outside working hours");
            }
        }
        if (!running.add(accountId)) {
            return Run.skipped("A run is already in progress");
        }
        try {
            FlipkartShipmentClient client = clients.forSeller(st);
            // Until the seller has switched auto-labels on, a run only looks: nothing may change at Flipkart.
            boolean lookOnly = LabelSettings.TEST.equals(st.getMode()) || !st.isEnabled();
            Run r = lookOnly ? lookOnly(st, client) : live(st, client);
            finish(st, r.message());
            return r;
        } catch (RuntimeException e) {
            log.error("Auto-label run failed for account {}: {}", accountId, e.getMessage());
            finish(st, "Could not reach Flipkart: " + e.getMessage());
            return new Run(true, 0, 0, 0, 1, "Could not reach Flipkart: " + e.getMessage());
        } finally {
            running.remove(accountId);
        }
    }

    private void finish(LabelSettings st, String message) {
        Instant now = Instant.now();
        String msg = message == null ? null : message.substring(0, Math.min(message.length(), 490));
        // a little random offset so a thousand sellers do not all call Flipkart in the same second
        Instant next = now.plusSeconds(Math.max(1, st.getIntervalMinutes()) * 60L + java.util.concurrent.ThreadLocalRandom.current().nextInt(0, 20));
        settingsRepo.recordRun(st.getAccountId(), now, msg, next);
    }

    // ------------------------------------------------------------------ TEST: record what would happen

    private Run lookOnly(LabelSettings st, FlipkartShipmentClient client) {
        Map<String, LabelProduct> prods = productMap(st.getAccountId());
        List<ShipmentInfo> approved = client.searchPreDispatch("APPROVED", SCAN_LIMIT);
        Set<String> seen = new HashSet<>();
        int would = 0;
        int needs = 0;
        for (ShipmentInfo s : approved) {
            seen.add(s.shipmentId());
            LabelJob j = jobFor(st.getAccountId(), s);
            if (LIVE.contains(j.getStatus())) {
                continue; // already handled for real: leave it alone
            }
            Evaluation e = evaluate(s, st, prods);
            j.setStatus(e.status());
            j.setMessage(e.reason());
            j.setUpdatedAt(Instant.now());
            jobs.save(j);
            if (LabelJob.WOULD_PACK.equals(e.status())) {
                would++;
            } else if (LabelJob.NEEDS_INFO.equals(e.status())) {
                needs++;
            }
        }
        // forget look-only rows for shipments Flipkart no longer lists (shipped, cancelled)
        for (LabelJob j : jobs.findByAccountIdAndStatusIn(st.getAccountId(), List.of(LabelJob.WOULD_PACK, LabelJob.NEEDS_INFO, LabelJob.HELD))) {
            if (LabelJob.KIND_SHIPMENT.equals(j.getKind()) && j.getShipmentId() != null && !seen.contains(j.getShipmentId())) {
                jobs.delete(j);
            }
        }
        int found = seen.size();
        return new Run(true, found, 0, 0, 0, "Looked at " + found + " order(s): would pack " + would + (needs > 0 ? ", " + needs + " need your attention" : "") + ". Nothing was changed at Flipkart.");
    }

    // ------------------------------------------------------------------ ASSISTED and FULL: do it

    private Run live(LabelSettings st, FlipkartShipmentClient client) {
        Long acct = st.getAccountId();
        Map<String, LabelProduct> prods = productMap(acct);
        int budget = Math.max(1, Math.min(st.getBatchSize(), 20));
        if (st.getStopAfterOrders() != null) {
            long today = handledToday(acct);
            budget = (int) Math.max(0, Math.min(budget, st.getStopAfterOrders() - today));
        }
        int packed = 0;
        int ready = 0;
        int failed = 0;
        int found = 0;
        int budgetStart = budget;

        // 1. shipments a previous run packed but did not finish: just fetch their label
        for (ShipmentInfo s : client.searchPreDispatch("PACKED", PACKED_LIMIT)) {
            found++;
            if (budget <= 0 || failed >= MAX_FAILURES_PER_RUN) {
                break;
            }
            LabelJob j = jobs.findByAccountIdAndShipmentId(acct, s.shipmentId()).orElse(null);
            if (j == null || !j.isPackedByUs() || j.getPdf() != null) {
                continue; // packed by the seller by hand, or its label is already stored
            }
            if (fetchLabel(client, st, j, s)) {
                ready++;
                budget--;
            } else {
                failed++;
            }
            pause(st);
        }

        // 2. new orders: pack, then fetch the label
        if (budget > 0 && failed < MAX_FAILURES_PER_RUN) {
            for (ShipmentInfo s : client.searchPreDispatch("APPROVED", SCAN_LIMIT)) {
                found++;
                LabelJob j = jobFor(acct, s);
                if (LIVE.contains(j.getStatus())) {
                    continue;
                }
                Evaluation e = evaluate(s, st, prods);
                if (!LabelJob.WOULD_PACK.equals(e.status())) { // held or missing information: it waits for the seller
                    j.setStatus(e.status());
                    j.setMessage(e.reason());
                    j.setUpdatedAt(Instant.now());
                    jobs.save(j);
                    continue;
                }
                if (!s.isDueForProcessing(OffsetDateTime.now(IST))) {
                    continue; // Flipkart refuses to pack before its dispatch-after date; skipping must not use the budget
                }
                if (budget <= 0 || failed >= MAX_FAILURES_PER_RUN) {
                    continue;
                }
                if (!pack(client, st, j, s, e.pack())) {
                    failed++;
                    continue;
                }
                packed++;
                budget--;
                if (fetchLabel(client, st, j, s)) {
                    ready++;
                } else {
                    failed++;
                }
                pause(st);
            }
        }

        // 3. full auto sends every finished label to the printer by itself
        if (LabelSettings.FULL.equals(st.getMode())) {
            for (LabelJob j : jobs.findByAccountIdAndStatusIn(acct, List.of(LabelJob.LABEL_READY))) {
                if (!j.isPrintRequested()) {
                    j.setPrintRequested(true);
                    j.setUpdatedAt(Instant.now());
                    jobs.save(j);
                }
            }
        }

        // 4. printed labels are marked ready to dispatch
        int dispatched = dispatchPrinted(acct, st, client);

        String msg = "Packed " + packed + ", labels ready " + ready + (dispatched > 0 ? ", ready to dispatch " + dispatched : "")
                + (failed > 0 ? ", " + failed + " failed (will retry)" : "")
                + (budgetStart <= 0 ? ". Daily order limit reached." : ".");
        return new Run(true, found, packed, ready, failed, msg);
    }

    /** Marks every PRINTED shipment ready to dispatch, when the seller chose that to happen right after printing. @return how many */
    public int dispatchPrinted(Long accountId) {
        LabelSettings st = settingsRepo.findByAccountId(accountId).orElse(null);
        if (st == null || !st.isFlipkartConnected() || !st.isEnabled() || LabelSettings.TEST.equals(st.getMode())) {
            return 0;
        }
        try {
            return dispatchPrinted(accountId, st, clients.forSeller(st));
        } catch (RuntimeException e) {
            log.warn("Dispatch after print failed for account {}: {}", accountId, e.getMessage());
            return 0;
        }
    }

    private int dispatchPrinted(Long acct, LabelSettings st, FlipkartShipmentClient client) {
        if (!LabelSettings.DISPATCH_AFTER_PRINT.equals(st.getDispatchWhen())) {
            return 0;
        }
        int n = 0;
        for (LabelJob j : jobs.findByAccountIdAndStatusIn(acct, List.of(LabelJob.PRINTED))) {
            if (LabelJob.KIND_SHIPMENT.equals(j.getKind()) && markReady(client, st, j)) {
                n++;
            }
        }
        return n;
    }

    /** Marks one printed shipment ready to dispatch at Flipkart. Used by the "Mark ready" button and after printing. */
    public boolean markReady(Long accountId, Long jobId) {
        LabelSettings st = settingsRepo.findByAccountId(accountId).orElseThrow();
        LabelJob j = jobs.findByIdAndAccountId(jobId, accountId).orElseThrow();
        if (!LabelJob.PRINTED.equals(j.getStatus())) {
            throw new IllegalStateException("Only a printed label can be marked ready to dispatch");
        }
        return markReady(clients.forSeller(st), st, j);
    }

    private boolean markReady(FlipkartShipmentClient client, LabelSettings st, LabelJob j) {
        try {
            OperationResult r = client.markReadyToDispatch(j.getShipmentId(), j.getLocationId() != null ? j.getLocationId() : st.getLocationId());
            if (!r.success()) {
                return failJob(st, j, "Printed, but marking it ready to dispatch failed: " + r.describe(), LabelJob.PRINTED);
            }
            j.setStatus(LabelJob.DISPATCHED);
            j.setMessage(null);
            j.setDispatchedAt(Instant.now());
            j.setUpdatedAt(Instant.now());
            jobs.save(j);
            return true;
        } catch (RuntimeException e) {
            return failJob(st, j, "Printed, but marking it ready to dispatch failed: " + e.getMessage(), LabelJob.PRINTED);
        }
    }

    // ------------------------------------------------------------------ steps

    private boolean pack(FlipkartShipmentClient client, LabelSettings st, LabelJob j, ShipmentInfo s, PackRequest req) {
        try {
            OperationResult r = client.pack(req);
            if (!r.success()) {
                return failJob(st, j, "Pack failed: " + r.describe(), LabelJob.FAILED);
            }
            j.setPackedByUs(true);
            jobs.save(j);
            return true;
        } catch (RuntimeException e) {
            return failJob(st, j, "Pack failed: " + e.getMessage(), LabelJob.FAILED);
        }
    }

    private boolean fetchLabel(FlipkartShipmentClient client, LabelSettings st, LabelJob j, ShipmentInfo s) {
        try {
            byte[] pdf = downloadWithRetry(client, s.shipmentId());
            j.setPdf(pdf);
            j.setStatus(LabelJob.LABEL_READY);
            j.setMessage(null);
            j.setUpdatedAt(Instant.now());
            jobs.save(j);
            return true;
        } catch (RuntimeException e) {
            return failJob(st, j, "Label download failed: " + e.getMessage(), LabelJob.FAILED);
        }
    }

    /** Right after packing, Flipkart answers INVALID_SHIPMENTS for a moment, so ask again a few times. */
    private byte[] downloadWithRetry(FlipkartShipmentClient client, String shipmentId) {
        for (int attempt = 1; ; attempt++) {
            try {
                return client.downloadLabel(shipmentId);
            } catch (FlipkartApiException e) {
                boolean notReady = e.getHttpStatus() == 400 && String.valueOf(e.getMessage()).contains("INVALID_SHIPMENTS");
                if (!notReady || attempt >= labelAttempts) {
                    throw e;
                }
                try {
                    Thread.sleep(labelRetryDelayMs);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw e;
                }
            }
        }
    }

    private boolean failJob(LabelSettings st, LabelJob j, String why, String status) {
        boolean first = !LabelJob.FAILED.equals(j.getStatus()) && (j.getMessage() == null || !j.getMessage().equals(why));
        j.setStatus(status);
        j.setMessage(why.substring(0, Math.min(why.length(), 490)));
        j.setUpdatedAt(Instant.now());
        jobs.save(j);
        log.error("Shipment {} (account {}): {}", j.getShipmentId(), j.getAccountId(), why);
        if (first && st.getAlertEmail() != null && !st.getAlertEmail().isBlank()) {
            mail.sendTo(st.getAlertEmail(), "Tamqor: a label needs attention", "Shipment " + j.getShipmentId() + ": " + why
                    + "\n\nTamqor will try again on the next run. Open Operations > Dispatch & labels to see it.");
        }
        return false;
    }

    private void pause(LabelSettings st) {
        int gap = Math.min(Math.max(0, st.getGapSeconds()), MAX_GAP_SECONDS);
        if (gap > 0) {
            try {
                Thread.sleep(gap * 1000L);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
    }

    // ------------------------------------------------------------------ deciding what to do with a shipment

    /** WOULD_PACK (everything needed is known), NEEDS_INFO (box size or GST missing) or HELD (the seller packs it by hand). */
    record Evaluation(String status, String reason, PackRequest pack) {
    }

    Evaluation evaluate(ShipmentInfo s, LabelSettings st, Map<String, LabelProduct> prods) {
        List<ShipmentInfo.OrderItem> items = s.orderItems() == null ? List.of() : s.orderItems();
        if (items.isEmpty()) {
            return new Evaluation(LabelJob.NEEDS_INFO, "Flipkart sent no order items for this shipment", null);
        }
        if (s.isOnHold()) {
            return new Evaluation(LabelJob.HELD, "On hold at Flipkart", null);
        }
        for (ShipmentInfo.OrderItem it : items) {
            LabelProduct row = prods.get(it.sku());
            if (row != null && row.isHold()) {
                return new Evaluation(LabelJob.HELD, "Held – pack by hand", null);
            }
        }
        // GST per item: the product's own rate, else the seller's default
        List<PackRequest.TaxItem> tax = new ArrayList<>();
        Set<String> orderIds = new LinkedHashSet<>();
        for (ShipmentInfo.OrderItem it : items) {
            LabelProduct row = prods.get(it.sku());
            BigDecimal rate = row != null && row.getGst() != null ? row.getGst() : st.getDefGst();
            if (rate == null) {
                return new Evaluation(LabelJob.NEEDS_INFO, "GST % missing for " + it.sku(), null);
            }
            tax.add(new PackRequest.TaxItem(it.orderItemId(), rate, it.quantity() == null ? 1 : it.quantity()));
            orderIds.add(it.orderId());
        }
        // box: the product's own size, else what Flipkart has on the listing, else the seller's default
        PackRequest.Dimensions own = largestOwnBox(items, prods);
        List<PackRequest.SubShipment> subs = new ArrayList<>();
        for (ShipmentInfo.SubShipment sub : s.subShipments() == null ? List.<ShipmentInfo.SubShipment>of() : s.subShipments()) {
            PackRequest.Dimensions d = own != null ? own : flipkartBox(sub);
            if (d == null && st.hasBoxDefault()) {
                d = new PackRequest.Dimensions(st.getDefLength(), st.getDefBreadth(), st.getDefHeight(), st.getDefWeightKg());
            }
            if (d == null) {
                return new Evaluation(LabelJob.NEEDS_INFO, "Box size missing", null);
            }
            subs.add(new PackRequest.SubShipment(sub.subShipmentId(), d));
        }
        if (subs.isEmpty()) {
            return new Evaluation(LabelJob.NEEDS_INFO, "Flipkart sent no sub-shipments for this shipment", null);
        }
        // Flipkart accepts only a plain date here; invoice numbers come from Flipkart's auto-invoicing
        String today = LocalDate.now(IST).toString();
        List<PackRequest.Invoice> invoices = orderIds.stream().map(o -> new PackRequest.Invoice(o, null, today)).toList();
        return new Evaluation(LabelJob.WOULD_PACK, null, new PackRequest(s.shipmentId(), s.locationId(), tax, subs, invoices));
    }

    private static PackRequest.Dimensions largestOwnBox(List<ShipmentInfo.OrderItem> items, Map<String, LabelProduct> prods) {
        PackRequest.Dimensions best = null;
        BigDecimal bestVol = BigDecimal.valueOf(-1);
        for (ShipmentInfo.OrderItem it : items) {
            LabelProduct p = prods.get(it.sku());
            if (p == null || p.getLength() == null || p.getBreadth() == null || p.getHeight() == null || p.getWeightKg() == null) {
                continue;
            }
            BigDecimal vol = p.getLength().multiply(p.getBreadth()).multiply(p.getHeight());
            if (vol.compareTo(bestVol) > 0) {
                bestVol = vol;
                best = new PackRequest.Dimensions(p.getLength(), p.getBreadth(), p.getHeight(), p.getWeightKg());
            }
        }
        return best;
    }

    private static PackRequest.Dimensions flipkartBox(ShipmentInfo.SubShipment sub) {
        if (sub.packages() == null) {
            return null;
        }
        return sub.packages().stream().map(ShipmentInfo.Package::dimensions)
                .filter(x -> x != null && x.length() != null && x.breadth() != null && x.height() != null && x.weight() != null)
                .max(Comparator.comparing(x -> x.length().multiply(x.breadth()).multiply(x.height())))
                .map(x -> new PackRequest.Dimensions(x.length(), x.breadth(), x.height(), x.weight())).orElse(null);
    }

    // ------------------------------------------------------------------ helpers

    private Map<String, LabelProduct> productMap(Long acct) {
        Map<String, LabelProduct> m = new LinkedHashMap<>();
        productsRepo.findByAccountIdOrderBySku(acct).forEach(p -> m.put(p.getSku(), p));
        return m;
    }

    /** The job row of a shipment, created on first sight and refreshed with what Flipkart says now. */
    private LabelJob jobFor(Long acct, ShipmentInfo s) {
        LabelJob j = jobs.findByAccountIdAndShipmentId(acct, s.shipmentId()).orElseGet(() -> {
            LabelJob n = new LabelJob();
            n.setAccountId(acct);
            n.setShipmentId(s.shipmentId());
            n.setStatus(LabelJob.WOULD_PACK);
            n.setCreatedAt(Instant.now());
            n.setUpdatedAt(Instant.now());
            return n;
        });
        List<ShipmentInfo.OrderItem> items = s.orderItems() == null ? List.of() : s.orderItems();
        j.setSku(items.stream().map(ShipmentInfo.OrderItem::sku).distinct().reduce((a, b) -> a + ", " + b).map(x -> x.substring(0, Math.min(x.length(), 390))).orElse(null));
        j.setQty(items.stream().mapToInt(i -> i.quantity() == null ? 1 : i.quantity()).sum());
        j.setOrderRef(items.isEmpty() ? null : items.get(0).orderId());
        j.setDispatchBy(s.dispatchByDate());
        j.setLocationId(s.locationId());
        return jobs.save(j);
    }

    private long handledToday(Long acct) {
        Instant start = LocalDate.now(IST).atStartOfDay(IST).toInstant();
        return jobs.findByAccountIdAndStatusIn(acct, LIVE).stream()
                .filter(j -> LabelJob.KIND_SHIPMENT.equals(j.getKind()) && j.getUpdatedAt() != null && !j.getUpdatedAt().isBefore(start)).count();
    }
}
