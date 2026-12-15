package com.ek.app.scheduler;

import java.time.Duration;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.FixedDelayTask;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.stereotype.Component;

import com.ek.app.flipkart.fulfillment.domain.ShipmentFulfillmentService;
import com.ek.app.service.NotificationService;

import lombok.extern.slf4j.Slf4j;

/**
 * Polls Flipkart and runs the pack -&gt; label -&gt; print -&gt; ready-to-dispatch pipeline.
 * <p>
 * Active only when {@code agent.enabled=true}. Runs every {@code agent.interval} (default 30m;
 * accepts forms like {@code 30m}, {@code 45s}, {@code 2h}, {@code PT30M}) after the previous run
 * finishes, and handles at most {@code agent.orders} shipments per run.
 */
@Component
@ConditionalOnProperty(name = "agent.enabled", havingValue = "true")
@Slf4j
public class LabelAgentScheduler implements SchedulingConfigurer {

    private final ShipmentFulfillmentService fulfillmentService;
    private final NotificationService notificationService;
    private final Duration interval;
    private final Duration initialDelay;

    private static final Pattern HUMAN = Pattern.compile(
            "(?i)^\\s*(\\d+)\\s*(ms|s|sec|secs|second|seconds|m|min|mins|minute|minutes|h|hr|hrs|hour|hours|d|day|days)?\\s*$");

    @Autowired
    public LabelAgentScheduler(
            ShipmentFulfillmentService fulfillmentService,
            NotificationService notificationService,
            @Value("${agent.interval:30m}") String interval,
            @Value("${agent.initial-delay:10s}") String initialDelay) {
        this(fulfillmentService, notificationService, parseDuration(interval, "agent.interval"),
                parseDuration(initialDelay, "agent.initial-delay"));
    }

    /**
     * Accepts 15m, 15min, 15 minutes, 900s, 2h, 1d, PT15M. A bare number means minutes
     * (Spring alone would read it as milliseconds).
     */
    static Duration parseDuration(String text, String property) {
        String t = text == null ? "" : text.trim();
        Matcher m = HUMAN.matcher(t);
        if (m.matches()) {
            long n = Long.parseLong(m.group(1));
            String unit = m.group(2) == null ? "m" : m.group(2).toLowerCase();
            if (unit.equals("ms")) {
                return Duration.ofMillis(n);
            }
            return switch (unit.charAt(0)) {
                case 's' -> Duration.ofSeconds(n);
                case 'h' -> Duration.ofHours(n);
                case 'd' -> Duration.ofDays(n);
                default -> Duration.ofMinutes(n);
            };
        }
        try {
            return Duration.parse(t);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException(property + " '" + text + "' is not a duration; use e.g. 15m, 15min, 900s, 2h", e);
        }
    }

    public LabelAgentScheduler(
            ShipmentFulfillmentService fulfillmentService,
            NotificationService notificationService,
            Duration interval,
            Duration initialDelay) {
        if (interval.isZero() || interval.isNegative()) {
            throw new IllegalArgumentException("agent.interval must be positive, got " + interval);
        }
        this.fulfillmentService = fulfillmentService;
        this.notificationService = notificationService;
        this.interval = interval;
        this.initialDelay = initialDelay;
    }

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        log.info("Fulfilment agent ENABLED: runs every {} (first run at {}), max {} order(s) per run",
                interval, java.time.ZonedDateTime.now().plus(initialDelay).truncatedTo(java.time.temporal.ChronoUnit.SECONDS),
                fulfillmentService.getMaxOrdersPerRun());
        registrar.addFixedDelayTask(new FixedDelayTask(this::processPendingShipments, interval, initialDelay));
    }

    void processPendingShipments() {
        log.info("Agent run - processing Flipkart shipments");
        try {
            fulfillmentService.runOnce();
        } catch (Exception e) {
            log.error("Agent run failed", e);
            notificationService.notifyAdmin("Agent run failed: " + e.getMessage());
        } finally {
            // Fixed-delay: the next run starts one interval after this one finishes.
            log.info("Next agent run at {} (in {})",
                    java.time.ZonedDateTime.now().plus(interval).truncatedTo(java.time.temporal.ChronoUnit.SECONDS), interval);
        }
    }
}
