package com.ek.app.flipkart.fulfillment.domain;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.ek.app.flipkart.fulfillment.dto.OperationResult;
import com.ek.app.flipkart.fulfillment.dto.PackRequest;
import com.ek.app.flipkart.fulfillment.dto.ShipmentInfo;
import com.ek.app.flipkart.listing.domain.FlipkartTokenProvider;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.extern.slf4j.Slf4j;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

@Component
@Slf4j
public class OkHttpFlipkartShipmentClient implements FlipkartShipmentClient {

    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");
    private static final int PAGE_SIZE = 20; // Flipkart maximum
    private static final int MAX_PAGES = 10;
    private static final byte[] PDF_MAGIC = "%PDF".getBytes();

    private final String baseUrl;
    private final FlipkartTokenProvider tokenProvider;
    private final OkHttpClient client = new OkHttpClient();
    private final ObjectMapper mapper = new ObjectMapper();

    public OkHttpFlipkartShipmentClient(
            @Value("${flipkart.api.base}") String baseUrl,
            FlipkartTokenProvider tokenProvider) {
        this.baseUrl = baseUrl;
        this.tokenProvider = tokenProvider;
    }

    @Override
    public List<ShipmentInfo> searchPreDispatch(String state, int maxResults) {
        Map<String, Object> body = Map.of(
                "filter", Map.of("type", "preDispatch", "states", List.of(state)),
                "pagination", Map.of("pageSize", Math.min(Math.max(1, maxResults), PAGE_SIZE)),
                "sort", Map.of("field", "dispatchByDate", "order", "asc"));
        List<ShipmentInfo> shipments = new ArrayList<>();
        JsonNode page = readJson(post("/sellers/v3/shipments/filter/", body));
        for (int pages = 1; ; pages++) {
            for (JsonNode node : page.path("shipments")) {
                try {
                    shipments.add(mapper.treeToValue(node, ShipmentInfo.class));
                } catch (IOException e) {
                    log.warn("Skipping unparseable shipment {}: {}", node.path("shipmentId").asText(), e.getMessage());
                }
            }
            String next = page.path("nextPageUrl").asText("");
            if (shipments.size() >= maxResults || !page.path("hasMore").asBoolean(false)
                    || next.isEmpty() || pages >= MAX_PAGES) {
                break;
            }
            page = readJson(get(withSellersPrefix(next)));
        }
        return shipments.size() > maxResults ? shipments.subList(0, maxResults) : shipments;
    }

    /** Flipkart returns {@code nextPageUrl} as {@code /v3/...} (without the {@code /sellers} the API needs). */
    private static String withSellersPrefix(String nextPageUrl) {
        return nextPageUrl.startsWith("/sellers/") ? nextPageUrl : "/sellers" + nextPageUrl;
    }

    @Override
    public OperationResult pack(PackRequest request) {
        JsonNode root = readJson(post("/sellers/v3/shipments/labels", Map.of("shipments", List.of(request))));
        return resultFor(root, request.shipmentId());
    }

    @Override
    public byte[] downloadLabel(String shipmentId) {
        byte[] bytes = post("/sellers/v3/shipments/" + shipmentId + "/labelOnly?reprint=true", null);
        if (bytes.length < PDF_MAGIC.length || !startsWith(bytes, PDF_MAGIC)) {
            throw new FlipkartApiException("Label for " + shipmentId + " is not a PDF", 200);
        }
        return bytes;
    }

    @Override
    public OperationResult markReadyToDispatch(String shipmentId, String locationId) {
        JsonNode root = readJson(post("/sellers/v3/shipments/dispatch",
                Map.of("shipmentIds", List.of(shipmentId), "locationId", locationId)));
        return resultFor(root, shipmentId);
    }

    /**
     * Pack and dispatch can return HTTP 200 with a per-shipment FAILURE, so look at the per-shipment
     * status. Flipkart's current docs call the field {@code status}; the older docs {@code processingStatus}.
     */
    private OperationResult resultFor(JsonNode root, String shipmentId) {
        for (JsonNode s : root.path("shipments")) {
            if (shipmentId.equals(s.path("shipmentId").asText())) {
                String status = s.hasNonNull("status") ? s.path("status").asText() : s.path("processingStatus").asText();
                if ("SUCCESS".equalsIgnoreCase(status)) {
                    return OperationResult.ok(shipmentId);
                }
                return OperationResult.failed(shipmentId,
                        s.path("errorCode").asText(null), s.path("errorMessage").asText(null));
            }
        }
        return OperationResult.failed(shipmentId, "NO_RESULT", "Flipkart response had no entry for the shipment");
    }

    private byte[] get(String path) {
        return execute(path, false, null);
    }

    private byte[] post(String path, Object body) {
        return execute(path, true, body);
    }

    private byte[] execute(String path, boolean isPost, Object body) {
        String token = tokenProvider.getToken();
        if (token == null || token.isBlank()) {
            throw new FlipkartApiException("Flipkart credentials are not configured", 0);
        }
        try {
            Request.Builder builder = new Request.Builder()
                    .url(baseUrl + path)
                    .header("Authorization", "Bearer " + token);
            if (isPost) {
                builder.post(RequestBody.create(body == null ? "" : mapper.writeValueAsString(body), JSON));
            } else {
                builder.get();
            }
            Request request = builder.build();
            try (Response response = client.newCall(request).execute()) {
                byte[] bytes = response.body() == null ? new byte[0] : response.body().bytes();
                if (!response.isSuccessful()) {
                    String text = new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
                    log.error("Flipkart {} {} failed: {} {}", isPost ? "POST" : "GET", stripQuery(path), response.code(), abbreviate(text));
                    throw new FlipkartApiException("Flipkart " + (isPost ? "POST " : "GET ") + stripQuery(path) + " failed with HTTP "
                            + response.code() + ": " + abbreviate(text), response.code());
                }
                return bytes;
            }
        } catch (IOException e) {
            throw new FlipkartApiException("Could not reach Flipkart (" + stripQuery(path) + ")", e);
        }
    }

    private JsonNode readJson(byte[] bytes) {
        try {
            return mapper.readTree(bytes);
        } catch (IOException e) {
            throw new FlipkartApiException("Flipkart returned a non-JSON response", e);
        }
    }

    private static boolean startsWith(byte[] data, byte[] prefix) {
        for (int i = 0; i < prefix.length; i++) {
            if (data[i] != prefix[i]) {
                return false;
            }
        }
        return true;
    }

    private static String stripQuery(String path) {
        int q = path.indexOf('?');
        return q < 0 ? path : path.substring(0, q);
    }

    private static String abbreviate(String s) {
        return s.length() <= 300 ? s : s.substring(0, 300) + "...";
    }
}
