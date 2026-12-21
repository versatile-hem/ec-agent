package com.ek.app.meesho.order.domain;

import com.ek.app.meesho.order.dto.AcceptOrdersRequest;
import com.ek.app.meesho.order.dto.LabelRequest;
import com.ek.app.meesho.order.dto.PendingOrder;
import com.ek.app.meesho.order.dto.PendingOrdersResponse;
import java.util.List;

import com.fasterxml.jackson.databind.JsonNode;

public interface MeeshoOrderService {

    /** Pending (not yet accepted/dispatched) orders from the Meesho supplier panel, all pages. */
    PendingOrdersResponse getPendingOrders();

    /**
     * Accepts pending orders (Meesho "Accept" = pending to ready-to-ship), as the panel does via
     * {@code POST /api/fulfillment/orders/reqPendingOrders}. Meesho processes the request in the background.
     *
     * @return Meesho's response (carries the request id)
     */
    JsonNode acceptOrders(AcceptOrdersRequest request);

    /** Progress of earlier accept requests ({@code fetchPendingOrdersHistory}): status, processed and failed counts. */
    JsonNode getAcceptHistory();

    /** Orders that are already accepted ("ready to ship"), all pages. The ones without a label have {@code needsLabelRequest()}. */
    PendingOrdersResponse getReadyToShipOrders();

    /**
     * Asks Meesho to generate the shipping labels of the given ready-to-ship orders, as the panel's "Download label"
     * does via {@code POST /api/fulfillment/orders/reqDownloadLabelV2}. Meesho prepares them in the background.
     * Acts on real orders, so an empty list is refused.
     *
     * @return Meesho's response (carries the request id)
     */
    JsonNode requestLabels(List<PendingOrder> orders);

    /** Meesho's label download history ({@code fetchLabelDownloadHistory}): each label request with its status and, once done, the PDF link. */
    List<LabelRequest> getLabelRequests();

    /** Downloads a finished label request's merged PDF from its signed link. Refuses links to anything but Google Cloud Storage. */
    byte[] downloadLabelPdf(String labelUrl);
}
