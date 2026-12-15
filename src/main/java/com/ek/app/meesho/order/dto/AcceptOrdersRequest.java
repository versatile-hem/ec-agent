package com.ek.app.meesho.order.dto;

import java.util.List;

/**
 * Which pending orders to accept (move to "ready to ship"). Give the {@code groupingKeys} to accept
 * (the {@code groupingKey} of each pending order), or set {@code all} to accept every pending order.
 * Accepting is a real action on customer orders, so an empty request does nothing and is rejected.
 */
public record AcceptOrdersRequest(List<String> groupingKeys, Boolean all) {
}
