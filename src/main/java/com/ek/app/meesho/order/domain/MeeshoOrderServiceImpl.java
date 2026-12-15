package com.ek.app.meesho.order.domain;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.ek.app.meesho.order.dto.AcceptOrdersRequest;
import com.ek.app.meesho.order.dto.PendingOrder;
import com.ek.app.meesho.order.dto.PendingOrdersResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.extern.slf4j.Slf4j;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * Reads pending orders through the supplier panel's own web API ({@code POST /api/fulfillment/orders}).
 * <p>
 * This is NOT an official seller API: it authenticates with the browser login cookie
 * ({@code connect.sid}), which expires, so {@code meesho.session-cookie} has to be refreshed from a
 * logged-in browser when Meesho answers 401/403.
 */
@Service
@Slf4j
public class MeeshoOrderServiceImpl implements MeeshoOrderService {

    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");
    private static final int PAGE_LIMIT = 50;
    private static final int MAX_PAGES = 20;

    private final OkHttpClient client = new OkHttpClient();
    private final ObjectMapper mapper = new ObjectMapper();
    private final String baseUrl;
    private final String supplierId;
    private final String identifier;
    private final String supplierName;
    private final String sessionCookie;
    private final String browserId;

    public MeeshoOrderServiceImpl(
            @Value("${meesho.base:https://supplier.meesho.com}") String baseUrl,
            @Value("${meesho.supplier-id:}") String supplierId,
            @Value("${meesho.identifier:}") String identifier,
            @Value("${meesho.supplier-name:}") String supplierName,
            @Value("${meesho.session-cookie:}") String sessionCookie,
            @Value("${meesho.browser-id:}") String browserId) {
        this.baseUrl = baseUrl;
        this.supplierId = supplierId;
        this.identifier = identifier;
        this.supplierName = supplierName;
        this.sessionCookie = sessionCookie;
        this.browserId = browserId;
    }

    @Override
    public PendingOrdersResponse getPendingOrders() {
        requireConfigured();
        List<PendingOrder> orders = new ArrayList<>();
        int total = 0;
        int labelNotDownloaded = 0;
        String cursor = null;
        for (int page = 1; page <= MAX_PAGES; page++) {
            JsonNode root = post("/api/fulfillment/orders", ordersBody(cursor));
            total = root.path("total_count").asInt(orders.size());
            labelNotDownloaded = root.path("label_not_downloaded_count").asInt(0);
            JsonNode subOrders = root.path("data").path("subOrders");
            int before = orders.size();
            for (JsonNode node : subOrders) {
                try {
                    orders.add(mapper.treeToValue(node, PendingOrder.class));
                } catch (IOException e) {
                    log.warn("Skipping unparseable Meesho order {}: {}", node.path("sub_order_num").asText(), e.getMessage());
                }
            }
            String next = root.path("cursor").asText("");
            if (orders.size() >= total || orders.size() == before || next.isEmpty() || next.equals(cursor)) {
                break;
            }
            cursor = next;
        }
        return new PendingOrdersResponse(total, labelNotDownloaded, orders);
    }

    @Override
    public JsonNode acceptOrders(AcceptOrdersRequest request) {
        requireConfigured();
        boolean all = request != null && Boolean.TRUE.equals(request.all());
        List<String> keys = request == null || request.groupingKeys() == null ? List.of() : request.groupingKeys();
        if (!all && keys.isEmpty()) {
            throw new IllegalArgumentException("give groupingKeys to accept, or all=true to accept every pending order");
        }
        List<Map<String, Object>> groups = new ArrayList<>();
        if (all) {
            for (PendingOrder o : getPendingOrders().orders()) {
                groups.add(group(o.groupingKey(), o.shipmentType()));
            }
        } else {
            for (String key : keys) {
                groups.add(group(key, key.toUpperCase().endsWith("_REVERSE") ? "reverse" : "forward"));
            }
        }
        if (groups.isEmpty()) {
            throw new IllegalStateException("there are no pending orders to accept");
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("supplier_details", supplierDetails());
        body.put("identifier", identifier);
        body.put("enable_hold", true);
        body.put("include_all", false);
        body.put("current_status", 1);
        body.put("requested_status", 3);
        body.put("max_transitions", 2000);
        body.put("filter", Map.of());
        body.put("groups", groups);
        body.put("child_supplier_identifier", null);
        body.put("child_supplier_id", null);
        log.info("Accepting {} Meesho order group(s)", groups.size());
        return post("/api/fulfillment/orders/reqPendingOrders", body);
    }

    @Override
    public JsonNode getAcceptHistory() {
        requireConfigured();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("supplier_id", Long.parseLong(supplierId));
        body.put("identifier", identifier);
        body.put("child_supplier_identifier", null);
        body.put("child_supplier_id", null);
        return post("/api/fulfillment/orders/fetchPendingOrdersHistory", body).path("data");
    }

    private static Map<String, Object> group(String groupingKey, String shipmentType) {
        Map<String, Object> g = new LinkedHashMap<>();
        g.put("grouping_key", groupingKey);
        g.put("sub_order_ids", List.of(groupingKey));
        g.put("shipment_type", shipmentType == null ? "forward" : shipmentType);
        return g;
    }

    private void requireConfigured() {
        if (supplierId.isBlank() || identifier.isBlank() || sessionCookie.isBlank()) {
            throw new IllegalStateException(
                    "Meesho is not configured: set meesho.supplier-id, meesho.identifier and meesho.session-cookie");
        }
    }

    private Map<String, Object> supplierDetails() {
        Map<String, Object> supplier = new LinkedHashMap<>();
        supplier.put("id", Long.parseLong(supplierId));
        supplier.put("identifier", identifier);
        supplier.put("name", supplierName);
        return supplier;
    }

    private Map<String, Object> ordersBody(String cursor) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("enable_hold", true);
        body.put("supplier_details", supplierDetails());
        body.put("cursor", cursor);
        body.put("limit", PAGE_LIMIT);
        body.put("status", 1);
        body.put("type", "pending");
        body.put("identifier", identifier);
        body.put("child_supplier_identifier", null);
        body.put("child_supplier_id", null);
        return body;
    }

    private JsonNode post(String path, Map<String, Object> body) {
        try {
            Request.Builder request = new Request.Builder()
                    .url(baseUrl + path)
                    .header("accept", "application/json, text/plain, */*")
                    .header("client-type", "d-web")
                    .header("client-package-version", "1.0.7")
                    .header("identifier", identifier)
                    .header("origin", baseUrl)
                    .header("referer", baseUrl + "/panel/v3/new/fulfillment/" + identifier + "/orders/pending")
                    .header("user-agent", "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/537.36 "
                            + "(KHTML, like Gecko) Chrome/157.0.0.0 Safari/537.36")
                    .header("cookie", cookieHeader())
                    .post(RequestBody.create(mapper.writeValueAsBytes(body), JSON));
            if (!browserId.isBlank()) {
                request.header("browser-id", browserId);
            }
            try (Response response = client.newCall(request.build()).execute()) {
                String text = response.body() == null ? "" : response.body().string();
                if (response.code() == 401 || response.code() == 403) {
                    throw new MeeshoApiException("Meesho rejected the session (HTTP " + response.code()
                            + "); log in to the supplier panel and refresh meesho.session-cookie", response.code());
                }
                if (!response.isSuccessful()) {
                    throw new MeeshoApiException("Meesho orders failed: HTTP " + response.code() + " " + abbreviate(text),
                            response.code());
                }
                try {
                    return mapper.readTree(text);
                } catch (IOException e) {
                    // Bot protection or a login page comes back as HTML with a 200.
                    throw new MeeshoApiException("Meesho did not return JSON (session expired or blocked?): "
                            + abbreviate(text), response.code());
                }
            }
        } catch (IOException e) {
            throw new MeeshoApiException("Meesho request failed: " + e.getMessage(), 0);
        }
    }

    private String cookieHeader() {
        // meesho.session-cookie is the connect.sid value, or already a full "name=value; ..." cookie string.
        String cookie = sessionCookie.contains("=") ? sessionCookie : "connect.sid=" + sessionCookie;
        return cookie + "; s_id=" + supplierId + "; current_az_identifier=" + identifier;
    }

    private static String abbreviate(String s) {
        String flat = s.replaceAll("\\s+", " ").trim();
        return flat.length() > 200 ? flat.substring(0, 200) + "..." : flat;
    }
}
