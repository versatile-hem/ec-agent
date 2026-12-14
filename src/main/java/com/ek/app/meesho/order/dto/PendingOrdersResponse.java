package com.ek.app.meesho.order.dto;

import java.util.List;

public record PendingOrdersResponse(int totalCount, int labelNotDownloadedCount, List<PendingOrder> orders) {
}
