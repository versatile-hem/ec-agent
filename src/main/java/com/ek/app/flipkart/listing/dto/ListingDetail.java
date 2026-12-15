package com.ek.app.flipkart.listing.dto;

import java.math.BigDecimal;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonAlias;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * One SKU's entry under {@code available} in the response of
 * {@code POST /listings/v3/details}. Unknown fields are ignored so new Flipkart
 * fields do not break parsing.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record ListingDetail(
        @JsonProperty("listing_id") String listingId,
        @JsonProperty("product_id") String productId,
        @JsonProperty("product_title") String productTitle,
        @JsonProperty("product_url") String productUrl,
        Price price,
        Tax tax,
        @JsonProperty("listing_status") String listingStatus,
        @JsonProperty("shipping_fees") ShippingFees shippingFees,
        String marketplace,
        @JsonProperty("fulfillment_profile") String fulfillmentProfile,
        Fulfillment fulfillment,
        List<Packaging> packages,
        List<Location> locations,
        @JsonProperty("address_label") AddressLabel addressLabel,
        @JsonProperty("dating_label") DatingLabel datingLabel,
        @JsonProperty("archived_status") String archivedStatus,
        @JsonProperty("orders_to_be_fulfilled") Integer ordersToBeFulfilled) {

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Price(
            BigDecimal mrp,
            // Docs say "flipkart_selling_price"; the live API sends "selling_price".
            @JsonProperty("flipkart_selling_price") @JsonAlias("selling_price") BigDecimal flipkartSellingPrice,
            String currency) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Tax(String hsn, @JsonProperty("tax_code") String taxCode) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record ShippingFees(BigDecimal local, BigDecimal zonal, BigDecimal national, String currency) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Fulfillment(
            @JsonProperty("dispatch_sla") Integer dispatchSla,
            @JsonProperty("shipping_provider") String shippingProvider,
            @JsonProperty("forbid_shipping") String forbidShipping,
            @JsonProperty("procurement_type") String procurementType) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Packaging(
            String id,
            String name,
            Dimensions dimensions,
            BigDecimal weight,
            String description,
            Handling handling,
            @JsonProperty("notional_value") NotionalValue notionalValue) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Dimensions(BigDecimal length, BigDecimal breadth, BigDecimal height) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Handling(Boolean fragile) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record NotionalValue(BigDecimal amount, String unit) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Location(String id, String status, Integer inventory) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    public record AddressLabel(
            @JsonProperty("manufacturer_details") List<String> manufacturerDetails,
            @JsonProperty("importer_details") List<String> importerDetails,
            @JsonProperty("packer_details") List<String> packerDetails,
            @JsonProperty("countries_of_origin") List<String> countriesOfOrigin) {
    }

    /** Epoch values are in seconds, as sent by Flipkart. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record DatingLabel(
            @JsonProperty("mfg_date") Long mfgDate,
            @JsonProperty("shelf_life") Long shelfLife,
            @JsonProperty("expiry_date") Long expiryDate) {
    }
}
