package com.ek.app.meesho.order.dto;

import java.util.List;

/**
 * Which ready-to-ship orders to request labels for: give the {@code groupingKeys} (from the ready-to-ship list), or set
 * {@code all} for every ready-to-ship order that has no label yet. An empty request does nothing and is rejected.
 */
public record RequestLabelsRequest(List<String> groupingKeys, Boolean all) {
}
