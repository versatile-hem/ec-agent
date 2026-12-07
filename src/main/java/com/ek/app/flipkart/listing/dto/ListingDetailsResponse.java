package com.ek.app.flipkart.listing.dto;

import java.util.List;
import java.util.Map;

/**
 * @param available   listing details keyed by SKU id
 * @param unavailable SKUs that do not exist on Flipkart
 * @param invalid     SKUs Flipkart rejected as malformed
 */
public record ListingDetailsResponse(
        Map<String, ListingDetail> available,
        List<String> unavailable,
        List<String> invalid) {
}
