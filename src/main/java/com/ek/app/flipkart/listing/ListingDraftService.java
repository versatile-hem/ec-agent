package com.ek.app.flipkart.listing;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.JsonNode;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Two-step create: prepare() validates and stores a draft, confirm() sends it to Flipkart.
 * An AI agent can never create or overwrite a listing in one call; a person (or an
 * explicit second call) has to confirm the exact payload that was shown.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class ListingDraftService {

    private static final Duration DRAFT_TTL = Duration.ofMinutes(30);
    private static final Set<String> LISTING_STATUS = Set.of("ACTIVE", "INACTIVE");
    private static final Set<String> SHIPPING_PROVIDERS = Set.of("FLIPKART", "SELLER", "FLIPKART_SELLER", "SELLER_FLIPKART");
    private static final Set<String> PROCUREMENT_TYPES = Set.of("REGULAR", "EXPRESS", "INTERNATIONAL", "MADE_TO_ORDER", "DOMESTIC");

    private final FlipkartListingClient listingClient;
    private final Map<String, Draft> drafts = new ConcurrentHashMap<>();

    public record Draft(String draftId, String sku, Map<String, Object> listing, Instant createdAt) {
    }

    public record PrepareResult(boolean valid, List<String> errors, List<String> warnings, Draft draft) {
    }

    /** Everything the tool needs to build one Flipkart CreateListingRequest. */
    public record NewListing(
            String sku,
            String productId,
            Integer mrp,
            Integer sellingPrice,
            String hsn,
            String taxCode,
            String listingStatus,
            String fulfillmentProfile,
            String shippingProvider,
            String procurementType,
            Integer dispatchSla,
            Integer shippingFeeLocal,
            Integer shippingFeeZonal,
            Integer shippingFeeNational,
            String packageName,
            Double lengthCm,
            Double breadthCm,
            Double heightCm,
            Double weightKg,
            String description,
            Boolean fragile,
            String locationId,
            Integer inventory,
            List<String> manufacturerDetails,
            List<String> packerDetails,
            List<String> importerDetails,
            List<String> countriesOfOrigin) {
    }

    public PrepareResult prepare(NewListing in) {
        purgeExpired();
        List<String> errors = new ArrayList<>();
        List<String> warnings = new ArrayList<>();

        String sku = trim(in.sku());
        if (sku == null) errors.add("sku is required");
        else if (sku.length() > 64) errors.add("sku must be 64 characters or fewer");

        String productId = trim(in.productId());
        if (productId == null) {
            errors.add("product_id (Flipkart FSN) is required - the product must already exist in Flipkart's catalog");
        } else if (productId.length() < 13 || productId.length() > 16) {
            errors.add("product_id must be 13-16 characters (Flipkart FSN)");
        }

        if (in.mrp() == null || in.mrp() <= 0) errors.add("mrp must be a positive whole number of rupees");
        if (in.sellingPrice() == null || in.sellingPrice() <= 0) errors.add("selling_price must be a positive whole number of rupees");
        if (in.mrp() != null && in.sellingPrice() != null && in.sellingPrice() > in.mrp()) {
            errors.add("selling_price cannot be higher than mrp");
        }

        if (trim(in.hsn()) == null) errors.add("hsn is required");
        if (trim(in.taxCode()) == null) errors.add("tax_code (Flipkart GST tax code) is required");

        String status = upper(in.listingStatus(), "INACTIVE");
        if (!LISTING_STATUS.contains(status)) errors.add("listing_status must be ACTIVE or INACTIVE");
        if ("ACTIVE".equals(status)) warnings.add("Listing will go live immediately (listing_status=ACTIVE)");

        String shippingProvider = upper(in.shippingProvider(), "FLIPKART");
        if (!SHIPPING_PROVIDERS.contains(shippingProvider)) errors.add("shipping_provider must be one of " + SHIPPING_PROVIDERS);
        String procurementType = upper(in.procurementType(), "REGULAR");
        if (!PROCUREMENT_TYPES.contains(procurementType)) errors.add("procurement_type must be one of " + PROCUREMENT_TYPES);
        String fulfillmentProfile = upper(in.fulfillmentProfile(), "NON_FBF");

        if (trim(in.locationId()) == null) errors.add("location_id (your warehouse location ID) is required");
        if (in.inventory() == null || in.inventory() < 0) errors.add("inventory must be 0 or more");

        List<String> countries = clean(in.countriesOfOrigin());
        if (countries.isEmpty()) countries = List.of("IN");
        List<String> manufacturer = clean(in.manufacturerDetails());
        if (manufacturer.isEmpty()) errors.add("manufacturer_details (name and address) is required");
        List<String> packer = clean(in.packerDetails());
        if (packer.isEmpty()) {
            packer = manufacturer;
            warnings.add("packer_details not given - using manufacturer_details");
        }
        List<String> importer = clean(in.importerDetails());
        boolean imported = countries.stream().anyMatch(c -> !"IN".equalsIgnoreCase(c));
        if (imported && importer.isEmpty()) {
            errors.add("importer_details is required when country of origin is not India");
        }

        boolean hasDims = in.lengthCm() != null || in.breadthCm() != null || in.heightCm() != null;
        if (hasDims && (in.lengthCm() == null || in.breadthCm() == null || in.heightCm() == null)) {
            errors.add("give all three package dimensions (length, breadth, height in cm)");
        }
        if (hasDims && in.weightKg() == null) errors.add("weight_kg is required when dimensions are given");
        if (!hasDims) warnings.add("No package dimensions - Flipkart may reject the listing or estimate shipping fees");
        if (in.description() != null && in.description().length() > 4000) {
            errors.add("description must be 4000 characters or fewer");
        }

        // ---- build the payload exactly as Flipkart expects ----
        Map<String, Object> listing = new LinkedHashMap<>();
        listing.put("product_id", productId);

        Map<String, Object> price = new LinkedHashMap<>();
        price.put("mrp", in.mrp());
        price.put("selling_price", in.sellingPrice());
        price.put("currency", "INR");
        listing.put("price", price);

        listing.put("tax", Map.of("hsn", nz(trim(in.hsn())), "tax_code", nz(trim(in.taxCode()))));
        listing.put("listing_status", status);

        if (in.shippingFeeLocal() != null || in.shippingFeeZonal() != null || in.shippingFeeNational() != null) {
            Map<String, Object> fees = new LinkedHashMap<>();
            fees.put("local", in.shippingFeeLocal() == null ? 0 : in.shippingFeeLocal());
            fees.put("zonal", in.shippingFeeZonal() == null ? 0 : in.shippingFeeZonal());
            fees.put("national", in.shippingFeeNational() == null ? 0 : in.shippingFeeNational());
            listing.put("shipping_fees", fees);
        }

        listing.put("fulfillment_profile", fulfillmentProfile);
        Map<String, Object> fulfillment = new LinkedHashMap<>();
        fulfillment.put("dispatch_sla", in.dispatchSla() == null ? 2 : in.dispatchSla());
        fulfillment.put("shipping_provider", shippingProvider);
        fulfillment.put("procurement_type", procurementType);
        listing.put("fulfillment", fulfillment);

        Map<String, Object> pkg = new LinkedHashMap<>();
        pkg.put("name", trim(in.packageName()) == null ? (sku == null ? "pkg-1" : sku + "-pkg") : trim(in.packageName()));
        if (hasDims) {
            Map<String, Object> dims = new LinkedHashMap<>();
            dims.put("length", in.lengthCm());
            dims.put("breadth", in.breadthCm());
            dims.put("height", in.heightCm());
            pkg.put("dimensions", dims);
            pkg.put("weight", in.weightKg());
        }
        if (in.description() != null && !in.description().isBlank()) pkg.put("description", in.description());
        pkg.put("handling", Map.of("fragile", Boolean.TRUE.equals(in.fragile())));
        listing.put("packages", List.of(pkg));

        Map<String, Object> location = new LinkedHashMap<>();
        location.put("id", nz(trim(in.locationId())));
        location.put("status", "ENABLED");
        location.put("inventory", in.inventory() == null ? 0 : in.inventory());
        listing.put("locations", List.of(location));

        Map<String, Object> addressLabel = new LinkedHashMap<>();
        addressLabel.put("manufacturer_details", manufacturer);
        addressLabel.put("packer_details", packer);
        if (!importer.isEmpty()) addressLabel.put("importer_details", importer);
        addressLabel.put("countries_of_origin", countries);
        listing.put("address_label", addressLabel);

        if (!errors.isEmpty()) {
            return new PrepareResult(false, errors, warnings, null);
        }
        Draft draft = new Draft(UUID.randomUUID().toString(), sku, listing, Instant.now());
        drafts.put(draft.draftId(), draft);
        return new PrepareResult(true, errors, warnings, draft);
    }

    /** Sends a prepared draft to Flipkart. The draft is used once and then removed. */
    public JsonNode confirm(String draftId) throws IOException {
        purgeExpired();
        Draft draft = draftId == null ? null : drafts.remove(draftId.trim());
        if (draft == null) {
            throw new IllegalArgumentException("Draft not found or expired (drafts live 30 minutes). Prepare it again.");
        }
        log.info("Creating Flipkart listing for SKU {} from draft {}", draft.sku(), draft.draftId());
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put(draft.sku(), draft.listing());
        return listingClient.createListings(payload);
    }

    // ------------------------------------------------------------------

    private void purgeExpired() {
        Instant cutoff = Instant.now().minus(DRAFT_TTL);
        drafts.values().removeIf(d -> d.createdAt().isBefore(cutoff));
    }

    private static String trim(String s) {
        return (s == null || s.isBlank()) ? null : s.trim();
    }

    private static String nz(String s) {
        return s == null ? "" : s;
    }

    private static String upper(String s, String fallback) {
        String t = trim(s);
        return t == null ? fallback : t.toUpperCase();
    }

    private static List<String> clean(List<String> in) {
        if (in == null) return List.of();
        return in.stream().filter(s -> s != null && !s.isBlank()).map(String::trim).toList();
    }
}
