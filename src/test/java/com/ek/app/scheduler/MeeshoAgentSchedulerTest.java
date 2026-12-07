package com.ek.app.scheduler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;

import com.ek.app.meesho.order.domain.MeeshoApiException;
import com.ek.app.meesho.order.domain.MeeshoOrderService;
import com.ek.app.meesho.order.dto.AcceptOrdersRequest;
import com.ek.app.meesho.order.dto.PendingOrder;
import com.ek.app.meesho.order.dto.PendingOrdersResponse;
import com.ek.app.service.NotificationService;

class MeeshoAgentSchedulerTest {

    private final MeeshoOrderService orders = mock(MeeshoOrderService.class);
    private final NotificationService notifications = mock(NotificationService.class);

    private static PendingOrder order(String key) {
        return new PendingOrder("S", "O", "sku", "p", "n", "v", 1, null, null, null, key, "forward", false, false, false, false);
    }

    private MeeshoAgentScheduler scheduler(int max) {
        return new MeeshoAgentScheduler(orders, notifications, Duration.ofMinutes(10), Duration.ofSeconds(15), max);
    }

    @Test
    void registersOneTaskEveryTenMinutes() {
        ScheduledTaskRegistrar registrar = new ScheduledTaskRegistrar();
        scheduler(50).configureTasks(registrar);
        assertEquals(1, registrar.getFixedDelayTaskList().size());
        assertEquals(Duration.ofMinutes(10).toMillis(), registrar.getFixedDelayTaskList().get(0).getIntervalDuration().toMillis());
    }

    @Test
    void acceptsEveryPendingOrderByItsGroupingKey() {
        when(orders.getPendingOrders()).thenReturn(new PendingOrdersResponse(2, 0, List.of(order("A_1_FORWARD"), order("B_1_FORWARD"))));

        scheduler(50).run();

        ArgumentCaptor<AcceptOrdersRequest> req = ArgumentCaptor.forClass(AcceptOrdersRequest.class);
        verify(orders).acceptOrders(req.capture());
        assertEquals(List.of("A_1_FORWARD", "B_1_FORWARD"), req.getValue().groupingKeys());
    }

    @Test
    void doesNothingWhenThereAreNoPendingOrders() {
        when(orders.getPendingOrders()).thenReturn(new PendingOrdersResponse(0, 0, List.of()));
        scheduler(50).run();
        verify(orders, never()).acceptOrders(any());
    }

    @Test
    void acceptsAtMostTheConfiguredNumberPerRun() {
        when(orders.getPendingOrders()).thenReturn(new PendingOrdersResponse(3, 0,
                List.of(order("A_1_FORWARD"), order("B_1_FORWARD"), order("C_1_FORWARD"))));
        scheduler(2).run();
        ArgumentCaptor<AcceptOrdersRequest> req = ArgumentCaptor.forClass(AcceptOrdersRequest.class);
        verify(orders).acceptOrders(req.capture());
        assertEquals(2, req.getValue().groupingKeys().size());
    }

    @Test
    void failureIsEmailedOnceNotOnEveryRun() {
        when(orders.getPendingOrders()).thenThrow(new MeeshoApiException("session expired", 401));
        MeeshoAgentScheduler s = scheduler(50);
        s.run();
        s.run();
        verify(notifications, times(1)).notifyAdmin("Meesho run failed: session expired");
    }
}
