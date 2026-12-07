package com.ek.app.flipkart.listing.app;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.ek.app.flipkart.listing.domain.FlipkartListingService;
import com.ek.app.flipkart.listing.dto.ListingDetailsRequest;
import com.ek.app.flipkart.listing.dto.ListingDetailsResponse;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/flipkart/listings")
public class FlipkartListingController {

    private final FlipkartListingService listingService;

    public FlipkartListingController(FlipkartListingService listingService) {
        this.listingService = listingService;
    }

    @PostMapping("/details")
    public ListingDetailsResponse details(@Valid @RequestBody ListingDetailsRequest request) {
        return listingService.getListingDetails(request.skuIds());
    }
}
