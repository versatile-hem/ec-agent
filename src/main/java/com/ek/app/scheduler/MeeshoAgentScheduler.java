package com.ek.app.scheduler;

import java.time.Duration;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Objects;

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

import lombok.extern.slf4j.Slf4j;

/**
 * Pulls pending Meesho orders and accepts them, every {@code meesho.agent.interval} (default 10m) after the
 * previous run finishes. Active only when {@code meesho.agent.enabled=true}. Accepts at most
 * {@code meesho.agent.orders} orders per run (default 50). Logs the next run time after every run.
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
    private String lastAlert;

    @Autowired
    public MeeshoAgentScheduler(
            MeeshoOrderService orders,
            NotificationService notifications,
            @Value("${meesho.agent.interval:10m}") String interval,
            @Value("${meesho.agent.initial-delay:15s}") String initialDelay,
            @Value("${meesho.agent.orders:50}") int maxOrders) {
        this(orders, notifications,
                LabelAgentScheduler.parseDuration(interval, "meesho.agent.interval"),
                LabelAgentScheduler.parseDuration(initialDelay, "meesho.agent.initial-delay"), maxOrders);
    }

    MeeshoAgentScheduler(MeeshoOrderService orders, NotificationService notifications,
            Duration interval, Duration initialDelay, int maxOrders) {
        if (interval.isZero() || interval.isNegative()) {
            throw new IllegalArgumentException("meesho.agent.interval must be positive, got " + interval);
        }
        this.orders = orders;
        this.notifications = notifications;
        this.interval = interval;
        this.initialDelay = initialDelay;
        this.maxOrders = Math.max(1, maxOrders);
    }

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        log.info("Meesho agent ENABLED: runs every {} (first run at {}), accepts up to {} order(s) per run",
                interval, at(initialDelay), maxOrders);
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
            lastAlert = null;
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

    private static ZonedDateTime at(Duration fromNow) {
        return ZonedDateTime.now().plus(fromNow).truncatedTo(ChronoUnit.SECONDS);
    }
}
