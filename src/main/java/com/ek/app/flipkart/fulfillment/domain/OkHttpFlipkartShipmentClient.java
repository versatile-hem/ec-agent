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
    public List<ShipmentInfo> searchPreDispatch(String state, int pageSize) {
        Map<String, Object> filter = new java.util.LinkedHashMap<>();
        filter.put("type", "preDispatch");
        filter.put("states", List.of(state));
        if ("APPROVED".equals(state)) {
            // Only shipments Flipkart will let us pack now (dispatchAfterDate <= now), so a backlog of
            // not-yet-due orders cannot fill the page and starve packable ones.
            filter.put("dispatchAfterDate", Map.of("to",
                    java.time.OffsetDateTime.now(java.time.ZoneId.of("Asia/Kolkata"))
                            .truncatedTo(java.time.temporal.ChronoUnit.SECONDS).toString()));
        }
        Map<String, Object> body = Map.of(
                "filter", filter,
                "pagination", Map.of("pageSize", pageSize),
                "sort", Map.of("field", "dispatchByDate", "order", "asc"));
        JsonNode root = readJson(post("/sellers/v3/shipments/filter/", body));
        List<ShipmentInfo> shipments = new ArrayList<>();
        for (JsonNode node : root.path("shipments")) {
            try {
                shipments.add(mapper.treeToValue(node, ShipmentInfo.class));
            } catch (IOException e) {
                log.warn("Skipping unparseable shipment {}: {}", node.path("shipmentId").asText(), e.getMessage());
            }
        }
        return shipments;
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

    private byte[] post(String path, Object body) {
        String token = tokenProvider.getToken();
        if (token == null || token.isBlank()) {
            throw new FlipkartApiException("Flipkart credentials are not configured", 0);
        }
        try {
            String json = body == null ? "" : mapper.writeValueAsString(body);
            Request request = new Request.Builder()
                    .url(baseUrl + path)
                    .header("Authorization", "Bearer " + token)
                    .post(RequestBody.create(json, JSON))
                    .build();
            try (Response response = client.newCall(request).execute()) {
                byte[] bytes = response.body() == null ? new byte[0] : response.body().bytes();
                if (!response.isSuccessful()) {
                    String text = new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
                    log.error("Flipkart POST {} failed: {} {}", path, response.code(), abbreviate(text));
                    throw new FlipkartApiException("Flipkart POST " + stripQuery(path) + " failed with HTTP "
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
