package com.ek.app.meesho.order.domain;

import com.ek.app.meesho.order.dto.AcceptOrdersRequest;
import com.ek.app.meesho.order.dto.PendingOrdersResponse;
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
}
