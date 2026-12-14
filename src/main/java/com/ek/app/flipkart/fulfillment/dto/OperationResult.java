package com.ek.app.flipkart.fulfillment.dto;

/** Per-shipment outcome of a pack or dispatch call ({@code processingStatus} SUCCESS/FAILURE). */
public record OperationResult(String shipmentId, boolean success, String errorCode, String errorMessage) {

    public static OperationResult ok(String shipmentId) {
        return new OperationResult(shipmentId, true, null, null);
    }

    public static OperationResult failed(String shipmentId, String errorCode, String errorMessage) {
        return new OperationResult(shipmentId, false, errorCode, errorMessage);
    }

    public String describe() {
        return (errorCode == null ? "" : errorCode) + (errorMessage == null ? "" : ": " + errorMessage);
    }
}
