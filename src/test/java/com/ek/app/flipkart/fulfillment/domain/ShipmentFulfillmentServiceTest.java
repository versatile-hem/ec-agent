package com.ek.app.flipkart.fulfillment.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;

import com.ek.app.flipkart.fulfillment.dto.OperationResult;
import com.ek.app.flipkart.fulfillment.dto.PackRequest;
import com.ek.app.flipkart.fulfillment.dto.ShipmentInfo;
import com.ek.app.flipkart.listing.domain.FlipkartListingService;
import com.ek.app.flipkart.listing.dto.ListingDetail;
import com.ek.app.flipkart.listing.dto.ListingDetailsResponse;
import com.ek.app.service.NotificationService;
import com.ek.app.service.PrinterService;
import com.fasterxml.jackson.databind.ObjectMapper;

class ShipmentFulfillmentServiceTest {

    private static final byte[] PDF = "%PDF-1.6".getBytes();

    private FlipkartShipmentClient client;
    private FlipkartListingService listings;
    private PrinterService printer;
    private NotificationService notifications;
    private ShipmentFulfillmentService service;

    @BeforeEach
    void setUp() throws Exception {
        client = mock(FlipkartShipmentClient.class);
        listings = mock(FlipkartListingService.class);
        printer = mock(PrinterService.class);
        notifications = mock(NotificationService.class);
        service = new ShipmentFulfillmentService(client, listings, printer, notifications, 20, true);

        when(client.searchPreDispatch(anyString(), anyInt())).thenReturn(List.of());
        ListingDetail detail = new ObjectMapper().readValue("{\"tax\":{\"tax_code\":\"GST_18\"}}", ListingDetail.class);
        when(listings.getListingDetails(anyList()))
                .thenReturn(new ListingDetailsResponse(Map.of("sku-a", detail), List.of(), List.of()));
        when(client.pack(any())).thenReturn(OperationResult.ok("SH1"));
        when(client.downloadLabel("SH1")).thenReturn(PDF);
        when(printer.printPdfs(anyList())).thenReturn(true);
        when(client.markReadyToDispatch("SH1", "LOC1")).thenReturn(OperationResult.ok("SH1"));
    }

    private static ShipmentInfo shipment(String id, boolean hold, String sku) {
        return shipment(id, hold, sku, "2020-01-01T00:00:00.000+05:30");
    }

    private static ShipmentInfo shipment(String id, boolean hold, String sku, String dispatchAfter) {
        return new ShipmentInfo(id, "LOC1", hold, "2099-12-08T14:00:00+05:30", dispatchAfter,
                List.of(new ShipmentInfo.OrderItem("OI1", "OD1", sku, 2, "APPROVED")),
                List.of(new ShipmentInfo.SubShipment("SS-1", List.of(new ShipmentInfo.Package("P1", sku,
                        new ShipmentInfo.Dimensions(new BigDecimal("26"), new BigDecimal("23"),
                                new BigDecimal("4"), new BigDecimal("0.4")))))));
    }

    private void approved(ShipmentInfo... s) {
        when(client.searchPreDispatch("APPROVED", 100)).thenReturn(List.of(s));
    }

    private void packed(ShipmentInfo... s) {
        when(client.searchPreDispatch("PACKED", 20)).thenReturn(List.of(s));
    }

    @Test
    void approvedShipmentIsPackedThenLabelledPrintedAndDispatchedInOrder() {
        approved(shipment("SH1", false, "sku-a"));

        var summary = service.runOnce();

        assertEquals(new ShipmentFulfillmentService.RunSummary(1, 1, 0), summary);
        InOrder order = inOrder(client, printer);
        ArgumentCaptor<PackRequest> pack = ArgumentCaptor.forClass(PackRequest.class);
        order.verify(client).pack(pack.capture());
        order.verify(client).downloadLabel("SH1");
        order.verify(printer).printPdfs(anyList());
        order.verify(client).markReadyToDispatch("SH1", "LOC1");

        PackRequest r = pack.getValue();
        assertEquals("LOC1", r.locationId());
        assertEquals(0, new BigDecimal("18").compareTo(r.taxItems().get(0).taxRate()));
        assertEquals(2, r.taxItems().get(0).quantity());
        assertEquals("SS-1", r.subShipments().get(0).subShipmentId());
        assertEquals(0, new BigDecimal("0.4").compareTo(r.subShipments().get(0).dimensions().weight()));
        assertEquals(true, r.invoices().get(0).invoiceDate().matches("\\d{4}-\\d{2}-\\d{2}"));
        assertEquals("OD1", r.invoices().get(0).orderId());
        assertEquals(null, r.invoices().get(0).invoiceNumber());
        verify(notifications, never()).notifyAdmin(anyString());
    }

    @Test
    void ordersSettingCapsTotalShipmentsHandledPerRunAndResumedOnesCountFirst() {
        ShipmentFulfillmentService capped = new ShipmentFulfillmentService(client, listings, printer, notifications, 1, true);
        when(client.searchPreDispatch("PACKED", 20)).thenReturn(List.of(shipment("SH1", false, "sku-a")));

        var summary = capped.runOnce();

        assertEquals(1, summary.dispatched());
        verify(client, never()).searchPreDispatch(eq("APPROVED"), anyInt());
        verify(client, never()).pack(any());
    }

    @Test
    void ordersSettingLimitsHowManyApprovedShipmentsArePacked() {
        ShipmentFulfillmentService capped = new ShipmentFulfillmentService(client, listings, printer, notifications, 1, true);
        when(client.searchPreDispatch("APPROVED", 100))
                .thenReturn(List.of(shipment("SH1", false, "sku-a"), shipment("SH2", false, "sku-a")));

        capped.runOnce();

        verify(client, times(1)).pack(any());
    }

    @Test
    void shipmentNotYetDueDoesNotUseUpTheBudgetOrBlockLaterShipments() {
        ShipmentFulfillmentService capped = new ShipmentFulfillmentService(client, listings, printer, notifications, 1, true);
        when(client.searchPreDispatch("APPROVED", 100)).thenReturn(List.of(
                shipment("EARLY", false, "sku-a", "2099-01-01T00:00:00.000+05:30"),
                shipment("SH1", false, "sku-a")));

        var summary = capped.runOnce();

        assertEquals(1, summary.packed());
        ArgumentCaptor<PackRequest> pack = ArgumentCaptor.forClass(PackRequest.class);
        verify(client, times(1)).pack(pack.capture());
        assertEquals("SH1", pack.getValue().shipmentId());
    }

    @Test
    void labelIsRetriedWhileFlipkartIsStillProcessingTheFreshlyPackedShipment() {
        ShipmentFulfillmentService retrying = new ShipmentFulfillmentService(client, listings, printer, notifications, 1, true, 5, 0);
        approved(shipment("SH1", false, "sku-a"));
        FlipkartApiException notReady = new FlipkartApiException(
                "Flipkart POST /x failed with HTTP 400: {\"errors\":[{\"code\":\"INVALID_SHIPMENTS\"}]}", 400);
        when(client.downloadLabel("SH1")).thenThrow(notReady).thenThrow(notReady).thenReturn(PDF);

        var summary = retrying.runOnce();

        assertEquals(1, summary.dispatched());
        verify(client, times(3)).downloadLabel("SH1");
        verify(client).markReadyToDispatch("SH1", "LOC1");
    }

    @Test
    void labelRetriesGiveUpAndLeaveShipmentPackedForTheNextRun() {
        ShipmentFulfillmentService retrying = new ShipmentFulfillmentService(client, listings, printer, notifications, 1, true, 3, 0);
        approved(shipment("SH1", false, "sku-a"));
        when(client.downloadLabel("SH1")).thenThrow(new FlipkartApiException("HTTP 400 INVALID_SHIPMENTS", 400));

        var summary = retrying.runOnce();

        assertEquals(1, summary.failed());
        verify(client, times(3)).downloadLabel("SH1");
        verify(client, never()).markReadyToDispatch(anyString(), anyString());
    }

    @Test
    void otherLabelErrorsAreNotRetried() {
        ShipmentFulfillmentService retrying = new ShipmentFulfillmentService(client, listings, printer, notifications, 1, true, 5, 0);
        approved(shipment("SH1", false, "sku-a"));
        when(client.downloadLabel("SH1")).thenThrow(new FlipkartApiException("HTTP 500", 500));

        retrying.runOnce();

        verify(client, times(1)).downloadLabel("SH1");
    }

    @Test
    void shipmentOnHoldIsNotPacked() {
        approved(shipment("SH1", true, "sku-a"));

        service.runOnce();

        verify(client, never()).pack(any());
    }

    @Test
    void missingTaxRateMeansNothingIsPackedAndAdminIsToldOnce() {
        approved(shipment("SH1", false, "unknown-sku"));

        service.runOnce();
        service.runOnce();

        verify(client, never()).pack(any());
        verify(notifications, times(1)).notifyAdmin(anyString());
    }

    @Test
    void packFailureStopsThatShipmentBeforeLabelOrDispatch() {
        approved(shipment("SH1", false, "sku-a"));
        when(client.pack(any())).thenReturn(OperationResult.failed("SH1", "ITEM_ON_HOLD", "on hold"));

        var summary = service.runOnce();

        assertEquals(1, summary.failed());
        verify(client, never()).downloadLabel(anyString());
        verify(client, never()).markReadyToDispatch(anyString(), anyString());
    }

    @Test
    void printFailureLeavesShipmentPackedAndNextRunResumesIt() {
        approved(shipment("SH1", false, "sku-a"));
        when(printer.printPdfs(anyList())).thenReturn(false);

        service.runOnce();
        verify(client, never()).markReadyToDispatch(anyString(), anyString());

        // Next tick: Flipkart now lists it as PACKED, printer works again.
        when(client.searchPreDispatch("APPROVED", 100)).thenReturn(List.of());
        packed(shipment("SH1", false, "sku-a"));
        when(printer.printPdfs(anyList())).thenReturn(true);

        var summary = service.runOnce();

        assertEquals(1, summary.dispatched());
        verify(client, times(1)).pack(any());
        verify(client).markReadyToDispatch("SH1", "LOC1");
    }

    @Test
    void dispatchFailureAfterPrintDoesNotPrintTheLabelAgain() {
        packed(shipment("SH1", false, "sku-a"));
        when(client.markReadyToDispatch("SH1", "LOC1"))
                .thenReturn(OperationResult.failed("SH1", "DEPENDENT_SYSTEM_CALL_FAILED", "later"))
                .thenReturn(OperationResult.ok("SH1"));

        service.runOnce();
        var second = service.runOnce();

        assertEquals(1, second.dispatched());
        verify(printer, times(1)).printPdfs(anyList());
        verify(client, times(2)).markReadyToDispatch("SH1", "LOC1");
    }

    @Test
    void exceptionsFromFlipkartAreContainedPerShipment() {
        approved(shipment("SH1", false, "sku-a"));
        when(client.pack(any())).thenThrow(new FlipkartApiException("boom", 500));

        var summary = service.runOnce();

        assertEquals(1, summary.failed());
        verify(notifications).notifyAdmin(eq("Pack failed for shipment SH1: boom"));
    }

    @Test
    void manualInvoicingIsRefusedBecauseNoInvoiceNumberSourceExists() {
        ShipmentFulfillmentService manual = new ShipmentFulfillmentService(client, listings, printer, notifications, 20, false);
        assertThrows(IllegalStateException.class, () -> manual.buildPackRequest(shipment("SH1", false, "sku-a")));
    }

    @Test
    void labelsOfAllShipmentsAreCollectedThenPrintedInOneBatchBeforeAnyDispatch() {
        approved(shipment("SH1", false, "sku-a"), shipment("SH2", false, "sku-a"));
        byte[] pdf2 = "%PDF-2".getBytes();
        when(client.pack(any())).thenReturn(OperationResult.ok("SH1"));
        when(client.downloadLabel("SH2")).thenReturn(pdf2);
        when(printer.printPdfs(anyList())).thenReturn(true);
        when(client.markReadyToDispatch("SH2", "LOC1")).thenReturn(OperationResult.ok("SH2"));

        var summary = service.runOnce();

        assertEquals(2, summary.dispatched());
        InOrder order = inOrder(client, printer);
        order.verify(client).downloadLabel("SH1");
        order.verify(client).downloadLabel("SH2");
        order.verify(printer).printPdfs(argThat(l -> l.size() == 2 && java.util.Arrays.equals(l.get(0), PDF) && java.util.Arrays.equals(l.get(1), pdf2)));
        order.verify(client).markReadyToDispatch("SH1", "LOC1");
        order.verify(client).markReadyToDispatch("SH2", "LOC1");
        verify(printer, times(1)).printPdfs(anyList());
    }

    @Test
    void labelThatFailedInOneRunIsPickedUpAgainInTheNextRun() {
        packed(shipment("SH1", false, "sku-a"));
        when(client.downloadLabel("SH1"))
                .thenThrow(new FlipkartApiException("boom", 500))
                .thenReturn(PDF);

        var first = service.runOnce();
        var second = service.runOnce();

        assertEquals(1, first.failed());
        assertEquals(0, first.dispatched());
        assertEquals(1, second.dispatched());
        verify(client, times(1)).markReadyToDispatch("SH1", "LOC1");
    }

    @Test
    void shipmentThatKeepsFailingDoesNotUseUpTheBudgetOrBlockNewOrders() {
        ShipmentFulfillmentService capped = new ShipmentFulfillmentService(client, listings, printer, notifications, 1, true);
        packed(shipment("STUCK", false, "sku-a"));
        approved(shipment("SH1", false, "sku-a"));
        when(client.downloadLabel("STUCK")).thenThrow(new FlipkartApiException("boom", 500));

        var summary = capped.runOnce();

        assertEquals(1, summary.packed());
        assertEquals(1, summary.dispatched());
        verify(client).markReadyToDispatch("SH1", "LOC1");
    }

    @Test
    void shipmentThatFailedBeforeIsTriedAfterHealthyOnes() {
        ShipmentFulfillmentService capped = new ShipmentFulfillmentService(client, listings, printer, notifications, 1, true);
        approved(shipment("BAD", false, "sku-bad"), shipment("SH1", false, "sku-a"));
        when(listings.getListingDetails(List.of("sku-bad")))
                .thenReturn(new ListingDetailsResponse(Map.of(), List.of(), List.of()));

        capped.runOnce(); // BAD fails (no tax rate) and SH1 is packed in the same run
        verify(client, times(1)).pack(any());

        // second run: BAD is now behind SH1 in the queue
        org.mockito.Mockito.clearInvocations(client);
        approved(shipment("BAD", false, "sku-bad"), shipment("SH1", false, "sku-a"));
        capped.runOnce();
        InOrder order = inOrder(client);
        order.verify(client).pack(argThat(r -> r.shipmentId().equals("SH1")));
    }
}
