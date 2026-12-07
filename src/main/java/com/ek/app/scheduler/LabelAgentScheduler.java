package com.ek.app.scheduler;

import java.time.Duration;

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

    public LabelAgentScheduler(
            ShipmentFulfillmentService fulfillmentService,
            NotificationService notificationService,
            @Value("${agent.interval:30m}") Duration interval,
            @Value("${agent.initial-delay:10s}") Duration initialDelay) {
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
        log.info("Fulfilment agent ENABLED: runs every {} (first run in {}), max {} order(s) per run",
                interval, initialDelay, fulfillmentService.getMaxOrdersPerRun());
        registrar.addFixedDelayTask(new FixedDelayTask(this::processPendingShipments, interval, initialDelay));
    }

    void processPendingShipments() {
        log.info("Agent run - processing Flipkart shipments");
        try {
            fulfillmentService.runOnce();
        } catch (Exception e) {
            log.error("Agent run failed", e);
            notificationService.notifyAdmin("Agent run failed: " + e.getMessage());
        }
    }
}
