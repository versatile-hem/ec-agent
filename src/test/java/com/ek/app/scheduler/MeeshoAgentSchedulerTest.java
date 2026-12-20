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
        return new PendingOrder("S", "O", "sku", "p", "n", "v", 1, null, null, null, key, "forward", false, false, false, false, false);
    }

    private MeeshoAgentScheduler scheduler(int max) {
        return new MeeshoAgentScheduler(orders, notifications, Duration.ofMinutes(10), Duration.ofSeconds(15), max);
    }

    private MeeshoAgentScheduler withLabels(int max) {
        return new MeeshoAgentScheduler(orders, notifications, Duration.ofMinutes(10), Duration.ofSeconds(15), max, true);
    }

    private static PendingOrder ready(String key, boolean label, boolean retrying) {
        return new PendingOrder("S", "O", "sku", "p", "n", "v", 1, null, null, null, key, "forward", label, false, false, false, retrying);
    }

    @Test
    void requestsLabelsOnlyForReadyOrdersThatHaveNoneAndAreNotRetried() {
        when(orders.getPendingOrders()).thenReturn(new PendingOrdersResponse(0, 0, List.of()));
        when(orders.getReadyToShipOrders()).thenReturn(new PendingOrdersResponse(3, 3,
                List.of(ready("A_1_FORWARD_9_1", false, false), ready("B_1_FORWARD_9_1", true, false), ready("C_1_FORWARD_9_1", false, true))));
        withLabels(50).run();
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<PendingOrder>> sent = ArgumentCaptor.forClass(List.class);
        verify(orders).requestLabels(sent.capture());
        assertEquals(List.of("A_1_FORWARD_9_1"), sent.getValue().stream().map(PendingOrder::groupingKey).toList());
    }

    @Test
    void acceptsFirstThenRequestsLabels() {
        when(orders.getPendingOrders()).thenReturn(new PendingOrdersResponse(1, 0, List.of(order("A_1_FORWARD"))));
        when(orders.getReadyToShipOrders()).thenReturn(new PendingOrdersResponse(1, 1, List.of(ready("Z_1_FORWARD_9_1", false, false))));
        withLabels(50).run();
        var inOrder = org.mockito.Mockito.inOrder(orders);
        inOrder.verify(orders).acceptOrders(any());
        inOrder.verify(orders).requestLabels(any());
    }

    @Test
    void requestsLabelsForAtMostTheConfiguredNumberPerRun() {
        when(orders.getPendingOrders()).thenReturn(new PendingOrdersResponse(0, 0, List.of()));
        when(orders.getReadyToShipOrders()).thenReturn(new PendingOrdersResponse(3, 3,
                List.of(ready("A_1_FORWARD_9_1", false, false), ready("B_1_FORWARD_9_1", false, false), ready("C_1_FORWARD_9_1", false, false))));
        withLabels(2).run();
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<PendingOrder>> sent = ArgumentCaptor.forClass(List.class);
        verify(orders).requestLabels(sent.capture());
        assertEquals(2, sent.getValue().size());
    }

    @Test
    void doesNotRequestAnythingWhenNoOrderIsWaitingForALabel() {
        when(orders.getPendingOrders()).thenReturn(new PendingOrdersResponse(0, 0, List.of()));
        when(orders.getReadyToShipOrders()).thenReturn(new PendingOrdersResponse(1, 0, List.of(ready("B_1_FORWARD_9_1", true, false))));
        withLabels(50).run();
        verify(orders, never()).requestLabels(any());
    }

    @Test
    void labelStepIsSkippedWhenSwitchedOff() {
        when(orders.getPendingOrders()).thenReturn(new PendingOrdersResponse(0, 0, List.of()));
        scheduler(50).run();
        verify(orders, never()).getReadyToShipOrders();
        verify(orders, never()).requestLabels(any());
    }

    @Test
    void aLabelRequestFailureIsEmailedOnceAndDoesNotUndoTheAccept() {
        when(orders.getPendingOrders()).thenReturn(new PendingOrdersResponse(1, 0, List.of(order("A_1_FORWARD"))));
        when(orders.getReadyToShipOrders()).thenReturn(new PendingOrdersResponse(1, 1, List.of(ready("Z_1_FORWARD_9_1", false, false))));
        when(orders.requestLabels(any())).thenThrow(new MeeshoApiException("Meesho orders failed: HTTP 400", 400));
        MeeshoAgentScheduler s = withLabels(50);
        s.run();
        s.run();
        verify(orders, times(2)).acceptOrders(any());
        verify(notifications, times(1)).notifyAdmin("Meesho run failed: Meesho orders failed: HTTP 400");
    }

    private final MeeshoLabelDownloads downloads = mock(MeeshoLabelDownloads.class);

    private MeeshoAgentScheduler withDownloads() {
        return new MeeshoAgentScheduler(orders, notifications, Duration.ofMinutes(10), Duration.ofSeconds(15), 50, true, downloads);
    }

    @Test
    void ourOwnLabelRequestIsRememberedAndTheFinishedPdfsAreCollectedEveryRun() throws Exception {
        when(orders.getPendingOrders()).thenReturn(new PendingOrdersResponse(0, 0, List.of()));
        when(orders.getReadyToShipOrders()).thenReturn(new PendingOrdersResponse(1, 1, List.of(ready("A_1_FORWARD_9_1", false, false))));
        when(downloads.knownRequestIds()).thenReturn(java.util.Set.of("old"));
        when(orders.requestLabels(any())).thenReturn(new com.fasterxml.jackson.databind.ObjectMapper().readTree("{\"request_id\":\"R9\"}"));
        when(downloads.rememberNewSince(java.util.Set.of("old"), "R9")).thenReturn(1);
        when(downloads.collect()).thenReturn(new MeeshoLabelDownloads.Result(1, List.of()));

        withDownloads().run();

        verify(downloads).rememberNewSince(java.util.Set.of("old"), "R9");
        verify(downloads).collect();
    }

    @Test
    void collectsFinishedPdfsEvenWhenNothingNewNeedsALabel() {
        when(orders.getPendingOrders()).thenReturn(new PendingOrdersResponse(0, 0, List.of()));
        when(orders.getReadyToShipOrders()).thenReturn(new PendingOrdersResponse(0, 0, List.of()));
        when(downloads.collect()).thenReturn(new MeeshoLabelDownloads.Result(0, List.of()));
        withDownloads().run();
        verify(downloads).collect();
        verify(orders, never()).requestLabels(any());
    }

    @Test
    void aDownloadProblemIsEmailedOnceAcrossRuns() {
        when(orders.getPendingOrders()).thenReturn(new PendingOrdersResponse(0, 0, List.of()));
        when(orders.getReadyToShipOrders()).thenReturn(new PendingOrdersResponse(0, 0, List.of()));
        when(downloads.collect()).thenReturn(new MeeshoLabelDownloads.Result(0, List.of("request r1 failed")));
        MeeshoAgentScheduler s = withDownloads();
        s.run();
        s.run();
        verify(notifications, times(1)).notifyAdmin("Meesho labels: request r1 failed");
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
