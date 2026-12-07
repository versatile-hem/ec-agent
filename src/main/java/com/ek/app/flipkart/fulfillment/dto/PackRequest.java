package com.ek.app.flipkart.fulfillment.dto;

import java.math.BigDecimal;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * One entry of {@code shipments} in {@code POST /sellers/v3/shipments/labels}
 * (Flipkart's "Pack" API). Field names match the API exactly.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PackRequest(
        String shipmentId,
        String locationId,
        List<TaxItem> taxItems,
        List<SubShipment> subShipments,
        List<Invoice> invoices) {

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record TaxItem(String orderItemId, BigDecimal taxRate, int quantity) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record SubShipment(String subShipmentId, Dimensions dimensions) {
    }

    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Dimensions(BigDecimal length, BigDecimal breadth, BigDecimal height, BigDecimal weight) {
    }

    /**
     * {@code invoiceDate} is an ISO date-time with offset. {@code invoiceNumber} may be null only
     * when the seller uses Flipkart auto-invoicing.
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Invoice(String orderId, String invoiceNumber, String invoiceDate) {
    }
}
