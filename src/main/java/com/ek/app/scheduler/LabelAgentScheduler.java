package com.ek.app.scheduler;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.ek.app.flipkart.fulfillment.domain.ShipmentFulfillmentService;
import com.ek.app.service.NotificationService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Polls Flipkart and runs the pack -&gt; label -&gt; print -&gt; ready-to-dispatch pipeline.
 * Active only when {@code agent.enabled=true}.
 */
@Component
@ConditionalOnProperty(name = "agent.enabled", havingValue = "true")
@RequiredArgsConstructor
@Slf4j
public class LabelAgentScheduler {

    private final ShipmentFulfillmentService fulfillmentService;
    private final NotificationService notificationService;

    @Scheduled(cron = "${agent.poll.cron:0 */5 * * * *}")
    public void processPendingShipments() {
        log.info("Agent run - processing Flipkart shipments");
        try {
            fulfillmentService.runOnce();
        } catch (Exception e) {
            log.error("Agent run failed", e);
            notificationService.notifyAdmin("Agent run failed: " + e.getMessage());
        }
    }
}
