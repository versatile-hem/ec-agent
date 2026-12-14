package com.ek.app.flipkart.listing;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.ek.app.flipkart.FlipkartApiException;
import com.ek.app.flipkart.FlipkartAuthService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * Thin wrapper over Flipkart Marketplace Seller API v3 - Listing Management.
 * Docs: https://seller.flipkart.com/api-docs/listing-api-docs/LMAPIOverview.html
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class FlipkartListingClient {

    public static final int MAX_SKUS_PER_CALL = 10;

    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");

    private final FlipkartAuthService authService;
    private final ObjectMapper mapper;
    private final OkHttpClient client = new OkHttpClient();

    @Value("${flipkart.api.base}")
    private String baseUrl;

    /**
     * POST /sellers/listings/v3/search - up to 500 listings per page.
     *
     * @param listingStatus ACTIVE, INACTIVE or null for all
     * @param pageId        null for the first page, else next_page_id from the previous call
     */
    public JsonNode searchListings(String listingStatus, String pageId) throws IOException {
        Map<String, Object> filters = new LinkedHashMap<>();
        if (listingStatus != null && !listingStatus.isBlank()) {
            filters.put("listing_status", listingStatus.trim().toUpperCase());
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("filters", filters);
        body.put("page_id", (pageId == null || pageId.isBlank()) ? null : pageId);
        return post("/sellers/listings/v3/search", body, "Listing search");
    }

    /** GET /sellers/listings/v3/{sku-ids} - current listing details for up to 10 SKUs. */
    public JsonNode getListings(List<String> skus) throws IOException {
        if (skus == null || skus.isEmpty()) {
            throw new IllegalArgumentException("At least one SKU is required");
        }
        if (skus.size() > MAX_SKUS_PER_CALL) {
            throw new IllegalArgumentException("Flipkart allows at most " + MAX_SKUS_PER_CALL + " SKUs per call");
        }
        String path = skus.stream()
                .map(s -> URLEncoder.encode(s.trim(), StandardCharsets.UTF_8))
                .collect(Collectors.joining(","));
        Request req = new Request.Builder()
                .url(baseUrl + "/sellers/listings/v3/" + path)
                .header("Authorization", "Bearer " + authService.getToken())
                .get()
                .build();
        return execute(req, "Get listings");
    }

    /**
     * POST /sellers/listings/v3 - create listings (map of SKU -> listing request, max 10).
     * NOTE: if a SKU already exists Flipkart OVERWRITES it, and HTTP 200 can still hold
     * per-SKU failures, so always inspect each SKU's "status".
     */
    public JsonNode createListings(Map<String, Object> skuToListing) throws IOException {
        if (skuToListing == null || skuToListing.isEmpty()) {
            throw new IllegalArgumentException("Nothing to create");
        }
        if (skuToListing.size() > MAX_SKUS_PER_CALL) {
            throw new IllegalArgumentException("Flipkart allows at most " + MAX_SKUS_PER_CALL + " SKUs per call");
        }
        return post("/sellers/listings/v3", skuToListing, "Create listing");
    }

    // ------------------------------------------------------------------

    private JsonNode post(String path, Object body, String operation) throws IOException {
        String json = mapper.writeValueAsString(body);
        log.debug("{} -> {} {}", operation, path, json);
        Request req = new Request.Builder()
                .url(baseUrl + path)
                .header("Authorization", "Bearer " + authService.getToken())
                .post(RequestBody.create(json, JSON))
                .build();
        return execute(req, operation);
    }

    private JsonNode execute(Request req, String operation) throws IOException {
        try (Response resp = client.newCall(req).execute()) {
            String body = resp.body() == null ? "" : resp.body().string();
            if (!resp.isSuccessful()) {
                log.warn("{} failed: HTTP {} {}", operation, resp.code(), body);
                throw new FlipkartApiException(operation, resp.code(), body);
            }
            return body.isBlank() ? mapper.createObjectNode() : mapper.readTree(body);
        }
    }
}
