package com.ek.app.flipkart.fulfillment.domain;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.ek.app.flipkart.fulfillment.dto.OperationResult;
import com.ek.app.flipkart.fulfillment.dto.PackRequest;
import com.ek.app.flipkart.fulfillment.dto.ShipmentInfo;
import com.ek.app.flipkart.listing.domain.FlipkartListingService;
import com.ek.app.flipkart.listing.dto.ListingDetail;
import com.ek.app.flipkart.listing.dto.ListingDetailsResponse;
import com.ek.app.service.NotificationService;
import com.ek.app.service.PrinterService;

import lombok.extern.slf4j.Slf4j;

/**
 * Runs the Flipkart fulfilment pipeline for one polling tick:
 * <ol>
 * <li>resume PACKED shipments (a previous run packed them but did not finish);</li>
 * <li>pack APPROVED shipments (Flipkart's "accept": invoice + tax + dimensions);</li>
 * <li>for each: download the label and save it to the label folder;</li>
 * <li>once all labels are collected, send them to the TSC printer in one batch print;</li>
 * <li>mark each printed shipment ready to dispatch.</li>
 * </ol>
 * Flipkart's own shipment state is the source of truth, so a failed step is simply
 * retried on the next tick. The one thing Flipkart cannot tell us is whether a
 * label was already printed, so printed ids are remembered in memory to avoid a
 * duplicate label when only the dispatch step failed.
 */
@Service
@Slf4j
public class ShipmentFulfillmentService {

    private static final ZoneId IST = ZoneId.of("Asia/Kolkata");
    private static final Pattern RATE = Pattern.compile("(\\d+(?:\\.\\d+)?)");
    private static final int FLIPKART_MAX_PAGE_SIZE = 20;
    /** Shipments scanned per run when looking for ones that are due (not-yet-due ones are skipped for free). */
    private static final int APPROVED_SCAN_LIMIT = 100;
    /** After this many failed shipments a run stops trying more, so a broken day does not hammer Flipkart. */
    private static final int MAX_FAILURES_PER_RUN = 5;

    private final FlipkartShipmentClient shipments;
    private final FlipkartListingService listings;
    private final PrinterService printer;
    private final NotificationService notifications;
    private final int maxOrdersPerRun;
    private final int labelAttempts;
    private final long labelRetryDelayMs;
    private final boolean autoInvoicing;
    private final Path labelDir;

    /** Shipments whose label was printed but not yet dispatched. */
    private final Set<String> printed = ConcurrentHashMap.newKeySet();
    /** Shipments an admin was already alerted about, so a stuck one does not mail every tick. */
    private final Set<String> alerted = ConcurrentHashMap.newKeySet();

    public ShipmentFulfillmentService(
            FlipkartShipmentClient shipments,
            FlipkartListingService listings,
            PrinterService printer,
            NotificationService notifications,
            int maxOrdersPerRun,
            boolean autoInvoicing) {
        this(shipments, listings, printer, notifications, maxOrdersPerRun, autoInvoicing, 1, 0,
                System.getProperty("java.io.tmpdir") + "/ec-agent-labels");
    }

    ShipmentFulfillmentService(
            FlipkartShipmentClient shipments,
            FlipkartListingService listings,
            PrinterService printer,
            NotificationService notifications,
            int maxOrdersPerRun,
            boolean autoInvoicing,
            int labelAttempts,
            long labelRetryDelayMs) {
        this(shipments, listings, printer, notifications, maxOrdersPerRun, autoInvoicing, labelAttempts,
                labelRetryDelayMs, System.getProperty("java.io.tmpdir") + "/ec-agent-labels");
    }

    @Autowired
    public ShipmentFulfillmentService(
            FlipkartShipmentClient shipments,
            FlipkartListingService listings,
            PrinterService printer,
            NotificationService notifications,
            @Value("${agent.orders:1}") int maxOrdersPerRun,
            @Value("${agent.auto-invoicing:true}") boolean autoInvoicing,
            @Value("${agent.label-attempts:8}") int labelAttempts,
            @Value("${agent.label-retry-delay-ms:3000}") long labelRetryDelayMs,
            @Value("${agent.label-dir:labels}") String labelDir) {
        this.labelDir = Path.of(labelDir);
        this.labelAttempts = Math.max(1, labelAttempts);
        this.labelRetryDelayMs = Math.max(0, labelRetryDelayMs);
        this.shipments = shipments;
        this.listings = listings;
        this.printer = printer;
        this.notifications = notifications;
        this.maxOrdersPerRun = Math.max(1, Math.min(maxOrdersPerRun, FLIPKART_MAX_PAGE_SIZE));
        this.autoInvoicing = autoInvoicing;
    }

    public record RunSummary(int packed, int dispatched, int failed) {
    }

    /** @return the most shipments one run will handle in total (resumed + newly packed) */
    public int getMaxOrdersPerRun() {
        return maxOrdersPerRun;
    }

    /** A packed shipment whose label is ready (file saved) and waits for the batch print. */
    private record Pending(ShipmentInfo shipment, Path file) {
    }

    public RunSummary runOnce() {
        int packed = 0;
        int failed = 0;
        int budget = maxOrdersPerRun;
        List<Pending> pending = new ArrayList<>();

        // A shipment that failed before is retried every run, but behind the healthy ones, and a failure does not
        // use up the budget: otherwise one stuck shipment would block all new orders (e.g. with agent.orders=1).
        for (ShipmentInfo s : failedLast(shipments.searchPreDispatch("PACKED", FLIPKART_MAX_PAGE_SIZE))) {
            if (budget <= 0 || failed >= MAX_FAILURES_PER_RUN) {
                break;
            }
            if (collect(s, pending)) {
                budget--;
            } else {
                failed++;
            }
        }

        boolean tryApproved = budget > 0 && failed < MAX_FAILURES_PER_RUN;
        for (ShipmentInfo s : tryApproved ? failedLast(shipments.searchPreDispatch("APPROVED", APPROVED_SCAN_LIMIT)) : List.<ShipmentInfo>of()) {
            if (budget <= 0 || failed >= MAX_FAILURES_PER_RUN) {
                break;
            }
            if (s.isOnHold()) {
                log.info("Shipment {} is on hold, skipping", s.shipmentId());
                continue;
            }
            if (!s.isDueForProcessing(OffsetDateTime.now(IST))) {
                // Not packable yet; skipping must not use up the budget or the same shipment would block the queue.
                log.info("Shipment {} is not due until {}, skipping", s.shipmentId(), s.dispatchAfterDate());
                continue;
            }
            if (!pack(s)) {
                failed++;
                continue;
            }
            budget--;
            packed++;
            if (!collect(s, pending)) {
                failed++;
            }
        }

        int dispatched = printAndDispatch(pending);
        failed += pending.size() - dispatched;
        log.info("Fulfilment run done: packed={}, dispatched={}, failed={}", packed, dispatched, failed);
        return new RunSummary(packed, dispatched, failed);
    }

    /** Same order, except shipments that already failed (and were alerted) go to the back. */
    private List<ShipmentInfo> failedLast(List<ShipmentInfo> list) {
        List<ShipmentInfo> sorted = new ArrayList<>(list);
        sorted.sort(Comparator.comparing(x -> alerted.contains(x.shipmentId()))); // stable: false first
        return sorted;
    }

    private boolean pack(ShipmentInfo s) {
        try {
            OperationResult result = shipments.pack(buildPackRequest(s));
            if (!result.success()) {
                return fail(s.shipmentId(), "Pack failed", result.describe());
            }
            alerted.remove(s.shipmentId());
            log.info("Packed shipment {}", s.shipmentId());
            return true;
        } catch (RuntimeException e) {
            return fail(s.shipmentId(), "Pack failed", e.getMessage());
        }
    }

    /**
     * Downloads the label of a PACKED shipment and saves it to the label folder; the print happens later,
     * once for the whole batch. A shipment already printed (only its dispatch failed) is queued for dispatch only.
     */
    private boolean collect(ShipmentInfo s, List<Pending> pending) {
        String id = s.shipmentId();
        try {
            if (printed.contains(id)) {
                pending.add(new Pending(s, null));
                return true;
            }
            byte[] label = downloadLabelWithRetry(id);
            pending.add(new Pending(s, saveLabel(id, label)));
            return true;
        } catch (RuntimeException e) {
            return fail(id, "Label download failed", e.getMessage());
        }
    }

    private Path saveLabel(String shipmentId, byte[] label) {
        try {
            Path dir = labelDir.resolve(LocalDate.now(IST).toString());
            Files.createDirectories(dir);
            Path file = dir.resolve(shipmentId + ".pdf");
            Files.write(file, label);
            log.info("Saved label {}", file.toAbsolutePath());
            return file;
        } catch (IOException e) {
            throw new IllegalStateException("could not save label: " + e.getMessage(), e);
        }
    }

    /** Prints all collected labels in one batch, then marks each ready to dispatch. @return how many were dispatched */
    private int printAndDispatch(List<Pending> pending) {
        if (pending.isEmpty()) {
            return 0;
        }
        List<Pending> toPrint = pending.stream().filter(p -> p.file() != null).toList();
        if (!toPrint.isEmpty()) {
            log.info("Printing {} label(s) in one batch", toPrint.size());
            List<byte[]> pdfs = new ArrayList<>();
            try {
                for (Pending p : toPrint) {
                    pdfs.add(Files.readAllBytes(p.file()));
                }
            } catch (IOException e) {
                toPrint.forEach(p -> fail(p.shipment().shipmentId(), "Printing failed", "cannot read saved label: " + e.getMessage()));
                return 0;
            }
            if (!printer.printPdfs(pdfs)) {
                // Shipments stay PACKED; the next run downloads and prints them again.
                toPrint.forEach(p -> fail(p.shipment().shipmentId(), "Printing failed", "printer did not accept the labels"));
                return dispatchAll(pending.stream().filter(p -> p.file() == null).toList());
            }
            toPrint.forEach(p -> printed.add(p.shipment().shipmentId()));
        }
        return dispatchAll(pending);
    }

    private int dispatchAll(List<Pending> items) {
        int dispatched = 0;
        for (Pending p : items) {
            String id = p.shipment().shipmentId();
            try {
                OperationResult result = shipments.markReadyToDispatch(id, p.shipment().locationId());
                if (!result.success()) {
                    fail(id, "Marked printed but dispatch failed", result.describe());
                    continue;
                }
                printed.remove(id);
                alerted.remove(id);
                dispatched++;
                log.info("Shipment {} is ready to dispatch", id);
            } catch (RuntimeException e) {
                fail(id, "Dispatch failed", e.getMessage());
            }
        }
        return dispatched;
    }

    /**
     * Right after a pack call Flipkart answers INVALID_SHIPMENTS ("current state of the shipment") for a
     * moment, so retry briefly. If it still fails the shipment stays PACKED and the next run resumes it.
     */
    private byte[] downloadLabelWithRetry(String shipmentId) {
        for (int attempt = 1; ; attempt++) {
            try {
                return shipments.downloadLabel(shipmentId);
            } catch (FlipkartApiException e) {
                boolean notReadyYet = e.getHttpStatus() == 400 && String.valueOf(e.getMessage()).contains("INVALID_SHIPMENTS");
                if (!notReadyYet || attempt >= labelAttempts) {
                    throw e;
                }
                log.info("Label for {} not ready yet (attempt {}/{}), retrying", shipmentId, attempt, labelAttempts);
                try {
                    Thread.sleep(labelRetryDelayMs);
                } catch (InterruptedException ie) {
                    Thread.currentThread().interrupt();
                    throw e;
                }
            }
        }
    }

    private boolean fail(String shipmentId, String what, String why) {
        log.error("{} for shipment {}: {}", what, shipmentId, why);
        if (alerted.add(shipmentId)) {
            notifications.notifyAdmin(what + " for shipment " + shipmentId + ": " + why);
        }
        return false;
    }

    PackRequest buildPackRequest(ShipmentInfo s) {
        if (!autoInvoicing) {
            throw new IllegalStateException(
                    "agent.auto-invoicing=false: invoice numbers are required but no source is configured");
        }
        List<ShipmentInfo.OrderItem> items = s.orderItems() == null ? List.of() : s.orderItems();
        if (items.isEmpty()) {
            throw new IllegalStateException("shipment has no order items");
        }

        Map<String, BigDecimal> taxBySku = taxRates(items);
        List<PackRequest.TaxItem> taxItems = new ArrayList<>();
        Set<String> orderIds = new LinkedHashSet<>();
        for (ShipmentInfo.OrderItem item : items) {
            BigDecimal rate = taxBySku.get(item.sku());
            if (rate == null) {
                throw new IllegalStateException("no tax rate found for SKU " + item.sku());
            }
            taxItems.add(new PackRequest.TaxItem(item.orderItemId(), rate,
                    item.quantity() == null ? 1 : item.quantity()));
            orderIds.add(item.orderId());
        }

        // Flipkart accepts only a plain date here; date-time values are rejected as "Unable to process JSON".
        String now = LocalDate.now(IST).toString();
        List<PackRequest.Invoice> invoices = orderIds.stream()
                .map(orderId -> new PackRequest.Invoice(orderId, null, now))
                .toList();

        return new PackRequest(s.shipmentId(), s.locationId(), taxItems, subShipments(s), invoices);
    }

    private List<PackRequest.SubShipment> subShipments(ShipmentInfo s) {
        List<PackRequest.SubShipment> out = new ArrayList<>();
        for (ShipmentInfo.SubShipment sub : s.subShipments() == null ? List.<ShipmentInfo.SubShipment>of() : s.subShipments()) {
            // For several packages Flipkart wants the dimensions of the largest one.
            ShipmentInfo.Dimensions d = sub.packages() == null ? null : sub.packages().stream()
                    .map(ShipmentInfo.Package::dimensions)
                    .filter(x -> x != null && x.length() != null && x.breadth() != null && x.height() != null)
                    .max(Comparator.comparing(x -> x.length().multiply(x.breadth()).multiply(x.height())))
                    .orElse(null);
            if (d == null) {
                throw new IllegalStateException("no package dimensions for sub-shipment " + sub.subShipmentId());
            }
            out.add(new PackRequest.SubShipment(sub.subShipmentId(),
                    new PackRequest.Dimensions(d.length(), d.breadth(), d.height(), d.weight())));
        }
        if (out.isEmpty()) {
            throw new IllegalStateException("shipment has no sub-shipments");
        }
        return out;
    }

    /** GST rate per SKU from the listing's {@code tax_code} (e.g. GST_18 -&gt; 18). */
    private Map<String, BigDecimal> taxRates(List<ShipmentInfo.OrderItem> items) {
        List<String> skus = items.stream().map(ShipmentInfo.OrderItem::sku).distinct().toList();
        ListingDetailsResponse response = listings.getListingDetails(skus);
        Map<String, BigDecimal> rates = new LinkedHashMap<>();
        response.available().forEach((sku, detail) -> {
            BigDecimal rate = parseRate(detail);
            if (rate != null) {
                rates.put(sku, rate);
            }
        });
        return rates;
    }

    private static BigDecimal parseRate(ListingDetail detail) {
        if (detail == null || detail.tax() == null || detail.tax().taxCode() == null) {
            return null;
        }
        Matcher m = RATE.matcher(detail.tax().taxCode());
        return m.find() ? new BigDecimal(m.group(1)) : null;
    }
}
