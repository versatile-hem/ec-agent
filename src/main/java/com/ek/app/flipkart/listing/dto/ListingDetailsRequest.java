package com.ek.app.flipkart.listing.dto;

import java.util.List;

import jakarta.validation.constraints.NotEmpty;

/** Request body for this app's endpoint. Any number of SKUs; batched to Flipkart's limit of 10. */
public record ListingDetailsRequest(@NotEmpty(message = "skuIds must not be empty") List<String> skuIds) {
}
