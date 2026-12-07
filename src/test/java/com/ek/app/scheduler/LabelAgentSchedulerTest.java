package com.ek.app.scheduler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.when;

import java.time.Duration;

import org.junit.jupiter.api.Test;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;

import com.ek.app.flipkart.fulfillment.domain.ShipmentFulfillmentService;
import com.ek.app.service.NotificationService;

class LabelAgentSchedulerTest {

    private final ShipmentFulfillmentService fulfillment = mock(ShipmentFulfillmentService.class);
    private final NotificationService notifications = mock(NotificationService.class);

    @Test
    void registersOneFixedDelayTaskWithTheConfiguredInterval() {
        when(fulfillment.getMaxOrdersPerRun()).thenReturn(1);
        LabelAgentScheduler scheduler = new LabelAgentScheduler(fulfillment, notifications,
                Duration.ofMinutes(30), Duration.ofSeconds(10));
        ScheduledTaskRegistrar registrar = new ScheduledTaskRegistrar();

        scheduler.configureTasks(registrar);

        assertEquals(1, registrar.getFixedDelayTaskList().size());
        assertEquals(Duration.ofMinutes(30).toMillis(), registrar.getFixedDelayTaskList().get(0).getIntervalDuration().toMillis());
        assertEquals(Duration.ofSeconds(10).toMillis(), registrar.getFixedDelayTaskList().get(0).getInitialDelayDuration().toMillis());
    }

    @Test
    void rejectsNonPositiveInterval() {
        assertThrows(IllegalArgumentException.class,
                () -> new LabelAgentScheduler(fulfillment, notifications, Duration.ZERO, Duration.ZERO));
    }

    @Test
    void aFailedRunIsReportedAndDoesNotEscape() {
        doThrow(new IllegalStateException("boom")).when(fulfillment).runOnce();
        LabelAgentScheduler scheduler = new LabelAgentScheduler(fulfillment, notifications,
                Duration.ofMinutes(30), Duration.ZERO);

        scheduler.processPendingShipments();

        verify(notifications).notifyAdmin("Agent run failed: boom");
    }

    @Test
    void intervalAcceptsHumanForms() {
        org.junit.jupiter.api.Assertions.assertEquals(Duration.ofMinutes(15), LabelAgentScheduler.parseDuration("15min", "x"));
        org.junit.jupiter.api.Assertions.assertEquals(Duration.ofMinutes(15), LabelAgentScheduler.parseDuration("15 minutes", "x"));
        org.junit.jupiter.api.Assertions.assertEquals(Duration.ofMinutes(15), LabelAgentScheduler.parseDuration("15m", "x"));
        org.junit.jupiter.api.Assertions.assertEquals(Duration.ofMinutes(15), LabelAgentScheduler.parseDuration("15", "x"));
        org.junit.jupiter.api.Assertions.assertEquals(Duration.ofSeconds(900), LabelAgentScheduler.parseDuration("900s", "x"));
        org.junit.jupiter.api.Assertions.assertEquals(Duration.ofHours(2), LabelAgentScheduler.parseDuration("2h", "x"));
        org.junit.jupiter.api.Assertions.assertEquals(Duration.ofMinutes(15), LabelAgentScheduler.parseDuration("PT15M", "x"));
        org.junit.jupiter.api.Assertions.assertThrows(IllegalArgumentException.class, () -> LabelAgentScheduler.parseDuration("soon", "x"));
    }
}
