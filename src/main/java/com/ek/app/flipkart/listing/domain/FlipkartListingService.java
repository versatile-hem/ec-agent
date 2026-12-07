package com.ek.app.flipkart.listing.domain;

import java.util.List;

import com.ek.app.flipkart.listing.dto.ListingDetailsResponse;

public interface FlipkartListingService {

    /** Flipkart accepts at most this many SKU ids per {@code /listings/v3/details} call. */
    int MAX_SKUS_PER_REQUEST = 10;

    /**
     * Fetches listing details via {@code POST /listings/v3/details}. Splits the
     * SKUs into batches of {@value #MAX_SKUS_PER_REQUEST} and merges the results.
     */
    ListingDetailsResponse getListingDetails(List<String> skuIds);
}
