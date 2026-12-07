package com.ek.app.flipkart.fulfillment.dto;

import java.math.BigDecimal;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * A shipment from {@code POST /sellers/v3/shipments/filter/}. Only the fields the
 * fulfilment pipeline needs are mapped; everything else is ignored.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ShipmentInfo(
        String shipmentId,
        String locationId,
        Boolean hold,
        String dispatchByDate,
        String dispatchAfterDate,
        List<OrderItem> orderItems,
        List<SubShipment> subShipments) {

    public boolean isOnHold() {
        return Boolean.TRUE.equals(hold);
    }

    /** Flipkart refuses to pack before {@code dispatchAfterDate} (INVALID_DISPATCH_AFTER_DATE). */
    public boolean isDueForProcessing(java.time.OffsetDateTime now) {
        if (dispatchAfterDate == null || dispatchAfterDate.isBlank()) {
            return true;
        }
        try {
            return !java.time.OffsetDateTime.parse(dispatchAfterDate).isAfter(now);
        } catch (java.time.format.DateTimeParseException e) {
            return true; // unknown format: let Flipkart decide
        }
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record OrderItem(String orderItemId, String orderId, String sku, Integer quantity, String status) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record SubShipment(String subShipmentId, List<Package> packages) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Package(String packageId, String packageSku, Dimensions dimensions) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Dimensions(BigDecimal length, BigDecimal breadth, BigDecimal height, BigDecimal weight) {
    }
}
