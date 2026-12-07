package com.ek.app.flipkart.fulfillment.domain;

import java.util.List;

import com.ek.app.flipkart.fulfillment.dto.OperationResult;
import com.ek.app.flipkart.fulfillment.dto.PackRequest;
import com.ek.app.flipkart.fulfillment.dto.ShipmentInfo;

/**
 * Flipkart Order Management calls used by the fulfilment pipeline.
 * <p>
 * Flipkart has no separate "accept" step: a shipment goes APPROVED -&gt; (pack =
 * generate label with invoice/tax/dimension details) PACKED -&gt; (dispatch) READY_TO_DISPATCH.
 */
public interface FlipkartShipmentClient {

    /**
     * {@code POST /sellers/v3/shipments/filter/} for pre-dispatch shipments in {@code state}, oldest
     * dispatch-by date first, following pagination until {@code maxResults} shipments are collected.
     */
    List<ShipmentInfo> searchPreDispatch(String state, int maxResults);

    /** {@code POST /sellers/v3/shipments/labels} (Pack API). Moves the shipment APPROVED -&gt; PACKED. */
    OperationResult pack(PackRequest request);

    /**
     * {@code POST /sellers/v3/shipments/{id}/labelOnly?reprint=true}. Always sent with
     * {@code reprint=true} so downloading can never pack a shipment as a side effect.
     *
     * @return the label PDF bytes
     */
    byte[] downloadLabel(String shipmentId);

    /** {@code POST /sellers/v3/shipments/dispatch}. Moves PACKED -&gt; READY_TO_DISPATCH. */
    OperationResult markReadyToDispatch(String shipmentId, String locationId);
}
