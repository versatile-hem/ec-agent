package com.ek.app.flipkart.listing.domain;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.ek.app.flipkart.listing.dto.ListingDetail;
import com.ek.app.flipkart.listing.dto.ListingDetailsResponse;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.extern.slf4j.Slf4j;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

@Service
@Slf4j
public class FlipkartListingServiceImpl implements FlipkartListingService {

    private static final String DETAILS_PATH = "/sellers/listings/v3/details";
    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");

    private final String baseUrl;
    private final FlipkartTokenProvider tokenProvider;
    private final OkHttpClient client = new OkHttpClient();
    private final ObjectMapper mapper = new ObjectMapper();

    public FlipkartListingServiceImpl(
            @Value("${flipkart.api.base}") String baseUrl,
            FlipkartTokenProvider tokenProvider) {
        this.baseUrl = baseUrl;
        this.tokenProvider = tokenProvider;
    }

    @Override
    public ListingDetailsResponse getListingDetails(List<String> skuIds) {
        List<String> skus = normalise(skuIds);
        if (skus.isEmpty()) {
            throw new IllegalArgumentException("At least one SKU id is required");
        }
        String token = tokenProvider.getToken();
        if (token == null || token.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Flipkart credentials are not configured (FLIPKART_APP_ID/FLIPKART_APP_SECRET or FLIPKART_TOKEN)");
        }

        Map<String, ListingDetail> available = new LinkedHashMap<>();
        List<String> unavailable = new ArrayList<>();
        List<String> invalid = new ArrayList<>();

        for (int i = 0; i < skus.size(); i += MAX_SKUS_PER_REQUEST) {
            List<String> batch = skus.subList(i, Math.min(i + MAX_SKUS_PER_REQUEST, skus.size()));
            JsonNode root = post(batch, token);
            readAvailable(root.path("available"), available);
            readStrings(root.path("unavailable"), unavailable);
            readStrings(root.path("invalid"), invalid);
        }
        return new ListingDetailsResponse(available, unavailable, invalid);
    }

    private JsonNode post(List<String> batch, String token) {
        String payload;
        try {
            payload = mapper.writeValueAsString(Map.of("sku_ids", batch));
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not serialise request", e);
        }

        Request request = new Request.Builder()
                .url(baseUrl + DETAILS_PATH)
                .addHeader("Authorization", "Bearer " + token)
                .post(RequestBody.create(payload, JSON))
                .build();

        try (Response response = client.newCall(request).execute()) {
            String body = response.body() == null ? "" : response.body().string();
            if (!response.isSuccessful()) {
                log.error("Flipkart {} failed: {} {}", DETAILS_PATH, response.code(), body);
                // Flipkart 400 => our input; anything else (incl. 401) is an upstream problem for our caller.
                HttpStatus status = response.code() == 400 ? HttpStatus.BAD_REQUEST : HttpStatus.BAD_GATEWAY;
                throw new ResponseStatusException(status,
                        "Flipkart listing details call failed with HTTP " + response.code() + errorSummary(body));
            }
            return mapper.readTree(body);
        } catch (IOException e) {
            log.error("Flipkart {} unreachable", DETAILS_PATH, e);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not reach Flipkart listing API");
        }
    }

    /**
     * {@code available} is documented as a map of SKU -> listing. Non-object values
     * (e.g. a stray {@code orders_to_be_fulfilled} counter) are skipped; the counter
     * is kept when it appears inside a listing.
     */
    private void readAvailable(JsonNode node, Map<String, ListingDetail> out) {
        if (!node.isObject()) {
            return;
        }
        node.fields().forEachRemaining(entry -> {
            if (entry.getValue().isObject()) {
                try {
                    out.put(entry.getKey(), mapper.treeToValue(entry.getValue(), ListingDetail.class));
                } catch (JsonProcessingException e) {
                    log.warn("Skipping unparseable listing for SKU {}: {}", entry.getKey(), e.getOriginalMessage());
                }
            }
        });
    }

    private void readStrings(JsonNode node, List<String> out) {
        if (node.isArray()) {
            node.forEach(n -> out.add(n.asText()));
        }
    }

    private String errorSummary(String body) {
        try {
            JsonNode first = mapper.readTree(body).path("errors").path(0);
            String description = first.path("description").asText("");
            return description.isEmpty() ? "" : ": " + description;
        } catch (IOException e) {
            return "";
        }
    }

    private List<String> normalise(List<String> skuIds) {
        Set<String> unique = new LinkedHashSet<>();
        if (skuIds != null) {
            for (String sku : skuIds) {
                if (sku != null && !sku.isBlank()) {
                    unique.add(sku.trim());
                }
            }
        }
        return new ArrayList<>(unique);
    }
}
