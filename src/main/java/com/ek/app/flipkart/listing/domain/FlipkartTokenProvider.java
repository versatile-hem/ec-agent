package com.ek.app.flipkart.listing.domain;

/** Supplies the bearer token for Flipkart Seller API calls. */
@FunctionalInterface
public interface FlipkartTokenProvider {

    /** @return a valid access token, or blank if none is configured */
    String getToken();
}
