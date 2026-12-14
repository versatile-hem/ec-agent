package com.ek.app.mcp.server;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Component;

import com.ek.app.flipkart.listing.FlipkartListingClient;
import com.ek.app.flipkart.listing.ListingDraftService;
import com.ek.app.flipkart.listing.ListingDraftService.NewListing;
import com.ek.app.flipkart.listing.ListingDraftService.PrepareResult;
import com.fasterxml.jackson.databind.JsonNode;

import lombok.RequiredArgsConstructor;

/**
 * Flipkart listing tools for the MCP server.
 *
 *  flipkart_search_listings        read  - page through all listings (500 per page)
 *  flipkart_get_listings           read  - details for up to 10 SKUs
 *  flipkart_prepare_new_listing    safe  - validate + build payload, returns draft_id (nothing sent)
 *  flipkart_confirm_new_listing    write - sends a prepared draft to Flipkart
 */
@Component
@RequiredArgsConstructor
public class FlipkartListingTools implements McpToolProvider {

    private final FlipkartListingClient listingClient;
    private final ListingDraftService draftService;

    @Override
    public List<McpTool> tools() {
        return List.of(searchListings(), getListings(), prepareNewListing(), confirmNewListing());
    }

    // ------------------------------------------------------------------ tools

    private McpTool searchListings() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("listing_status", enumProp("Filter by status. Leave out for all listings.", "ACTIVE", "INACTIVE"));
        props.put("page_id", prop("string", "Leave out for the first page. For the next page pass next_page_id from the previous result (only when has_more is true)."));
        return new McpTool(
                "flipkart_search_listings",
                "List the seller's Flipkart listings (SKU, FSN/product_id, listing_id), up to 500 per page. "
                        + "Use has_more / next_page_id to fetch further pages.",
                schema(props, List.of()),
                args -> listingClient.searchListings(text(args, "listing_status"), text(args, "page_id")));
    }

    private McpTool getListings() {
        Map<String, Object> props = new LinkedHashMap<>();
        Map<String, Object> skus = new LinkedHashMap<>();
        skus.put("type", "array");
        skus.put("items", Map.of("type", "string"));
        skus.put("minItems", 1);
        skus.put("maxItems", FlipkartListingClient.MAX_SKUS_PER_CALL);
        skus.put("description", "Seller SKU IDs, at most 10.");
        props.put("skus", skus);
        return new McpTool(
                "flipkart_get_listings",
                "Get current Flipkart listing details (price, stock, status, fulfillment) for up to 10 seller SKUs.",
                schema(props, List.of("skus")),
                args -> listingClient.getListings(textList(args, "skus")));
    }

    private McpTool prepareNewListing() {
        Map<String, Object> p = new LinkedHashMap<>();
        p.put("sku", prop("string", "Your seller SKU for this listing (max 64 chars), e.g. EK-TEDDY-30CM."));
        p.put("product_id", prop("string", "Flipkart product ID / FSN (13-16 chars). The product must already exist in Flipkart's catalog."));
        p.put("mrp", prop("integer", "MRP in whole rupees."));
        p.put("selling_price", prop("integer", "Selling price in whole rupees (not above MRP)."));
        p.put("hsn", prop("string", "HSN code, e.g. 9503 for toys."));
        p.put("tax_code", prop("string", "Flipkart GST tax code (see the tax codes on Seller Hub > My Listings)."));
        p.put("listing_status", enumProp("ACTIVE goes live immediately. Default INACTIVE (safer).", "ACTIVE", "INACTIVE"));
        p.put("fulfillment_profile", prop("string", "Flipkart fulfillment profile. Default NON_FBF (you ship from your warehouse)."));
        p.put("shipping_provider", enumProp("Who ships to the customer. Default FLIPKART.", "FLIPKART", "SELLER", "FLIPKART_SELLER", "SELLER_FLIPKART"));
        p.put("procurement_type", enumProp("How stock is procured. Default REGULAR.", "REGULAR", "EXPRESS", "INTERNATIONAL", "MADE_TO_ORDER", "DOMESTIC"));
        p.put("dispatch_sla", prop("integer", "Days needed to get the item ready to dispatch. Default 2."));
        p.put("shipping_fee_local", prop("integer", "Shipping fee charged to buyers in your city (non-Flipkart-Assured listings)."));
        p.put("shipping_fee_zonal", prop("integer", "Shipping fee for buyers in your zone."));
        p.put("shipping_fee_national", prop("integer", "Shipping fee for buyers elsewhere in India."));
        p.put("package_name", prop("string", "Your name for the package. Default <sku>-pkg."));
        p.put("length_cm", prop("number", "Packed length in cm."));
        p.put("breadth_cm", prop("number", "Packed breadth in cm."));
        p.put("height_cm", prop("number", "Packed height in cm."));
        p.put("weight_kg", prop("number", "Packed weight in kg (required with dimensions)."));
        p.put("description", prop("string", "Package description shown on the product page (max 4000 chars)."));
        p.put("fragile", prop("boolean", "True if the contents are fragile."));
        p.put("location_id", prop("string", "Your Flipkart warehouse location ID."));
        p.put("inventory", prop("integer", "Units in stock at that location."));
        p.put("manufacturer_details", stringArray("Manufacturer name and address, e.g. [\"Earendel Online Service Pvt Ltd, Sector 46, Faridabad, Haryana\"]."));
        p.put("packer_details", stringArray("Packer name and address. Defaults to manufacturer_details."));
        p.put("importer_details", stringArray("Importer name and address. Required if country of origin is not India."));
        p.put("countries_of_origin", stringArray("ISO-2 country codes, e.g. [\"IN\"] or [\"CN\"]. Default [\"IN\"]."));

        return new McpTool(
                "flipkart_prepare_new_listing",
                "Step 1 of 2 for creating a Flipkart listing. Validates the details and builds the exact Flipkart payload, "
                        + "but sends NOTHING to Flipkart. Returns a draft_id plus the payload, errors and warnings. "
                        + "Show the payload to the user and only call flipkart_confirm_new_listing after they approve it. "
                        + "Note: if the SKU already exists on Flipkart, confirming will overwrite that listing.",
                schema(p, List.of("sku", "product_id", "mrp", "selling_price", "hsn", "tax_code",
                        "location_id", "inventory", "manufacturer_details")),
                args -> {
                    NewListing in = new NewListing(
                            text(args, "sku"), text(args, "product_id"),
                            integer(args, "mrp"), integer(args, "selling_price"),
                            text(args, "hsn"), text(args, "tax_code"),
                            text(args, "listing_status"), text(args, "fulfillment_profile"),
                            text(args, "shipping_provider"), text(args, "procurement_type"),
                            integer(args, "dispatch_sla"),
                            integer(args, "shipping_fee_local"), integer(args, "shipping_fee_zonal"), integer(args, "shipping_fee_national"),
                            text(args, "package_name"),
                            number(args, "length_cm"), number(args, "breadth_cm"), number(args, "height_cm"), number(args, "weight_kg"),
                            text(args, "description"), bool(args, "fragile"),
                            text(args, "location_id"), integer(args, "inventory"),
                            textList(args, "manufacturer_details"), textList(args, "packer_details"),
                            textList(args, "importer_details"), textList(args, "countries_of_origin"));
                    PrepareResult r = draftService.prepare(in);
                    Map<String, Object> out = new LinkedHashMap<>();
                    out.put("valid", r.valid());
                    out.put("errors", r.errors());
                    out.put("warnings", r.warnings());
                    if (r.valid()) {
                        out.put("draft_id", r.draft().draftId());
                        out.put("sku", r.draft().sku());
                        out.put("payload", r.draft().listing());
                        out.put("next_step", "Show this payload to the user. After they approve, call flipkart_confirm_new_listing with this draft_id. Drafts expire in 30 minutes.");
                    }
                    return out;
                });
    }

    private McpTool confirmNewListing() {
        Map<String, Object> props = new LinkedHashMap<>();
        props.put("draft_id", prop("string", "draft_id returned by flipkart_prepare_new_listing."));
        return new McpTool(
                "flipkart_confirm_new_listing",
                "Step 2 of 2: sends an approved draft to Flipkart and creates (or overwrites) the listing. "
                        + "Only call this after the user has explicitly approved the payload from flipkart_prepare_new_listing. "
                        + "Check each SKU's status in the result: Flipkart can return HTTP 200 with a per-SKU failure.",
                schema(props, List.of("draft_id")),
                args -> draftService.confirm(text(args, "draft_id")));
    }

    // ------------------------------------------------------------------ schema helpers

    private static Map<String, Object> schema(Map<String, Object> properties, List<String> required) {
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("type", "object");
        s.put("properties", properties);
        if (!required.isEmpty()) s.put("required", required);
        s.put("additionalProperties", false);
        return s;
    }

    private static Map<String, Object> prop(String type, String description) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("type", type);
        m.put("description", description);
        return m;
    }

    private static Map<String, Object> enumProp(String description, String... values) {
        Map<String, Object> m = prop("string", description);
        m.put("enum", List.of(values));
        return m;
    }

    private static Map<String, Object> stringArray(String description) {
        Map<String, Object> m = prop("array", description);
        m.put("items", Map.of("type", "string"));
        return m;
    }

    // ------------------------------------------------------------------ argument helpers

    private static String text(JsonNode args, String field) {
        JsonNode n = args.get(field);
        return (n == null || n.isNull()) ? null : n.asText();
    }

    private static Integer integer(JsonNode args, String field) {
        JsonNode n = args.get(field);
        if (n == null || n.isNull()) return null;
        if (n.isNumber()) return n.intValue();
        try {
            return Integer.valueOf(n.asText().trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(field + " must be a whole number");
        }
    }

    private static Double number(JsonNode args, String field) {
        JsonNode n = args.get(field);
        if (n == null || n.isNull()) return null;
        if (n.isNumber()) return n.doubleValue();
        try {
            return Double.valueOf(n.asText().trim());
        } catch (NumberFormatException e) {
            throw new IllegalArgumentException(field + " must be a number");
        }
    }

    private static Boolean bool(JsonNode args, String field) {
        JsonNode n = args.get(field);
        return (n == null || n.isNull()) ? null : n.asBoolean();
    }

    private static List<String> textList(JsonNode args, String field) {
        JsonNode n = args.get(field);
        List<String> out = new ArrayList<>();
        if (n == null || n.isNull()) return out;
        if (n.isArray()) {
            n.forEach(x -> out.add(x.asText()));
        } else {
            out.add(n.asText()); // tolerate a single string
        }
        return out;
    }
}
