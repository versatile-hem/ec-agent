package com.ek.app.scheduler;

import java.nio.file.Path;
import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.FixedDelayTask;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.stereotype.Component;

import com.ek.app.meesho.order.domain.MeeshoOrderService;
import com.ek.app.meesho.order.dto.AcceptOrdersRequest;
import com.ek.app.meesho.order.dto.PendingOrder;
import com.ek.app.meesho.order.dto.PendingOrdersResponse;
import com.ek.app.service.NotificationService;
import com.ek.app.service.PrinterService;
import com.fasterxml.jackson.databind.JsonNode;

import lombok.extern.slf4j.Slf4j;

/**
 * Pulls pending Meesho orders and accepts them, then asks Meesho to generate the labels of accepted ("ready to ship")
 * orders that have none yet, every {@code meesho.agent.interval} (default 10m) after the previous run finishes.
 * Active only when {@code meesho.agent.enabled=true}. Accepts, and requests labels for, at most
 * {@code meesho.agent.orders} orders per run (default 50). The label step can be switched off with
 * {@code meesho.agent.request-labels=false}. Orders accepted in this run show up as ready to ship a little later,
 * so their labels are requested on the next run. Finished label requests are downloaded as PDFs into
 * {@code meesho.label-dir} (default {@code labels/meesho}, one folder per day) and printed on the label printer
 * (trimmed from Meesho's A4 page to the label); {@code meesho.agent.print-labels=false} saves them without printing. Logs the next run time after every run.
 * <p>
 * Uses the supplier panel's web API with a browser login cookie: when it expires every run fails until
 * {@code meesho.session-cookie} is refreshed (the admin is emailed once per distinct error).
 */
@Component
@ConditionalOnProperty(name = "meesho.agent.enabled", havingValue = "true")
@Slf4j
public class MeeshoAgentScheduler implements SchedulingConfigurer {

    private final MeeshoOrderService orders;
    private final NotificationService notifications;
    private final Duration interval;
    private final Duration initialDelay;
    private final int maxOrders;
    private final boolean requestLabels;
    private final MeeshoLabelDownloads downloads;
    private String lastAlert;

    @Autowired
    public MeeshoAgentScheduler(
            MeeshoOrderService orders,
            NotificationService notifications,
            @Value("${meesho.agent.interval:10m}") String interval,
            @Value("${meesho.agent.initial-delay:15s}") String initialDelay,
            @Value("${meesho.agent.orders:50}") int maxOrders,
            @Value("${meesho.agent.request-labels:true}") boolean requestLabels,
            @Value("${meesho.label-dir:labels/meesho}") String labelDir,
            @Value("${meesho.agent.print-labels:true}") boolean printLabels,
            PrinterService printer) {
        this(orders, notifications,
                LabelAgentScheduler.parseDuration(interval, "meesho.agent.interval"),
                LabelAgentScheduler.parseDuration(initialDelay, "meesho.agent.initial-delay"), maxOrders, requestLabels,
                requestLabels ? new MeeshoLabelDownloads(orders, Path.of(labelDir), printLabels ? printer::printPdf : null) : null);
    }

    /** Requests labels but does not download them (used by tests). */
    MeeshoAgentScheduler(MeeshoOrderService orders, NotificationService notifications,
            Duration interval, Duration initialDelay, int maxOrders, boolean requestLabels) {
        this(orders, notifications, interval, initialDelay, maxOrders, requestLabels, null);
    }

    /** Accept-only, as before the label step existed. */
    MeeshoAgentScheduler(MeeshoOrderService orders, NotificationService notifications,
            Duration interval, Duration initialDelay, int maxOrders) {
        this(orders, notifications, interval, initialDelay, maxOrders, false);
    }

    MeeshoAgentScheduler(MeeshoOrderService orders, NotificationService notifications,
            Duration interval, Duration initialDelay, int maxOrders, boolean requestLabels, MeeshoLabelDownloads downloads) {
        if (interval.isZero() || interval.isNegative()) {
            throw new IllegalArgumentException("meesho.agent.interval must be positive, got " + interval);
        }
        this.orders = orders;
        this.notifications = notifications;
        this.interval = interval;
        this.initialDelay = initialDelay;
        this.maxOrders = Math.max(1, maxOrders);
        this.requestLabels = requestLabels;
        this.downloads = downloads;
    }

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        log.info("Meesho agent ENABLED: runs every {} (first run at {}), accepts up to {} order(s) per run, label requests {}",
                interval, at(initialDelay), maxOrders, requestLabels ? "ON" : "off");
        registrar.addFixedDelayTask(new FixedDelayTask(this::run, interval, initialDelay));
    }

    void run() {
        log.info("Meesho run - fetching pending orders");
        try {
            PendingOrdersResponse pending = orders.getPendingOrders();
            List<String> keys = pending.orders().stream()
                    .map(PendingOrder::groupingKey)
                    .filter(Objects::nonNull)
                    .limit(maxOrders)
                    .toList();
            if (keys.isEmpty()) {
                log.info("Meesho run done: no pending orders");
            } else {
                orders.acceptOrders(new AcceptOrdersRequest(keys, null));
                log.info("Meesho run done: accepted {} of {} pending order(s)", keys.size(), pending.totalCount());
            }
            boolean clean = true;
            if (requestLabels) {
                requestLabelsForReadyOrders();
                clean = collectLabels();
            }
            if (clean) {
                lastAlert = null;
            }
        } catch (Exception e) {
            log.error("Meesho run failed: {}", e.getMessage());
            String message = "Meesho run failed: " + e.getMessage();
            if (!message.equals(lastAlert)) {
                lastAlert = message;
                notifications.notifyAdmin(message);
            }
        } finally {
            log.info("Next Meesho run at {} (in {})", at(interval), interval);
        }
    }

    /** Asks Meesho for the labels of accepted orders that have none yet (and are not being retried by Meesho itself). */
    private void requestLabelsForReadyOrders() {
        List<PendingOrder> waiting = orders.getReadyToShipOrders().orders().stream()
                .filter(PendingOrder::needsLabelRequest)
                .limit(maxOrders)
                .toList();
        if (waiting.isEmpty()) {
            log.info("Meesho run done: no ready-to-ship orders waiting for a label");
            return;
        }
        Set<String> before = downloads == null ? Set.of() : downloads.knownRequestIds();
        JsonNode answer = orders.requestLabels(waiting);
        log.info("Meesho run done: requested labels for {} order(s)", waiting.size());
        if (downloads != null) {
            int mine = downloads.rememberNewSince(before, answer == null ? null : answer.path("request_id").asText(null));
            if (mine == 0) {
                log.warn("The label request did not show up in Meesho's history yet; its PDF will not be downloaded automatically");
            }
        }
    }

    /** Saves the PDFs of finished label requests. @return false when something needs the admin's attention (already emailed once). */
    private boolean collectLabels() {
        if (downloads == null) {
            return true;
        }
        MeeshoLabelDownloads.Result result = downloads.collect();
        if (result.saved() > 0 || result.printed() > 0) {
            log.info("Meesho run done: saved {} label file(s), printed {} request(s)", result.saved(), result.printed());
        }
        if (result.problems().isEmpty()) {
            return true;
        }
        String message = "Meesho labels: " + String.join("; ", result.problems());
        log.error(message);
        if (!message.equals(lastAlert)) {
            lastAlert = message;
            notifications.notifyAdmin(message);
        }
        return false;
    }

    private static ZonedDateTime at(Duration fromNow) {
        return ZonedDateTime.now().plus(fromNow).truncatedTo(ChronoUnit.SECONDS);
    }
}
