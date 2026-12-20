package com.ek.app.meesho.order.domain;

import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.ek.app.meesho.order.dto.AcceptOrdersRequest;
import com.ek.app.meesho.order.dto.LabelRequest;
import com.ek.app.meesho.order.dto.PendingOrder;
import com.ek.app.meesho.order.dto.PendingOrdersResponse;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.extern.slf4j.Slf4j;
import okhttp3.HttpUrl;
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
    private static final String PAGE_PENDING = "pending";
    private static final String PAGE_READY_TO_SHIP = "ready-to-ship";
    // Copied from the panel's own "Download label" request; to be confirmed against a forward (non-exchange) order.
    private static final int LABEL_CURRENT_STATUS = 1;
    private static final int LABEL_REQUESTED_STATUS = 101;
    private static final java.util.regex.Pattern TRAILING_COUNTERS = java.util.regex.Pattern.compile("^(.*)_\\d+_\\d+$");
    private static final int MAX_PAGES = 20;
    private static final int MAX_LABEL_BYTES = 30 * 1024 * 1024;

    private final OkHttpClient client = new OkHttpClient();
    /** Label links are signed Google Cloud Storage links; nothing else is ever fetched. Tests may widen this. */
    private java.util.function.Predicate<HttpUrl> labelLinkAllowed = u -> u.isHttps() && u.host().endsWith(".googleapis.com");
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
        return listOrders(1, "pending", PAGE_PENDING);
    }

    @Override
    public PendingOrdersResponse getReadyToShipOrders() {
        return listOrders(3, "ready_to_ship", PAGE_READY_TO_SHIP);
    }

    private PendingOrdersResponse listOrders(int status, String type, String panelPage) {
        requireConfigured();
        List<PendingOrder> orders = new ArrayList<>();
        int total = 0;
        int labelNotDownloaded = 0;
        String cursor = null;
        for (int page = 1; page <= MAX_PAGES; page++) {
            JsonNode root = post("/api/fulfillment/orders", ordersBody(cursor, status, type), panelPage);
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
    public JsonNode requestLabels(List<PendingOrder> orders) {
        requireConfigured();
        if (orders == null || orders.isEmpty()) {
            throw new IllegalArgumentException("give the ready-to-ship orders to request labels for");
        }
        List<Map<String, Object>> groups = new ArrayList<>();
        for (PendingOrder o : orders) {
            if (o.groupingKey() == null) {
                continue;
            }
            Map<String, Object> g = new LinkedHashMap<>();
            g.put("grouping_key", o.groupingKey());
            g.put("sub_order_ids", List.of(subOrderId(o.groupingKey())));
            g.put("shipment_type", o.shipmentType() == null ? "forward" : o.shipmentType().toLowerCase());
            groups.add(g);
        }
        if (groups.isEmpty()) {
            throw new IllegalArgumentException("none of the orders has a grouping key");
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("supplier_details", supplierDetails());
        body.put("identifier", identifier);
        body.put("enable_hold", true);
        body.put("include_all", false);
        body.put("current_status", LABEL_CURRENT_STATUS);
        body.put("requested_status", LABEL_REQUESTED_STATUS);
        body.put("max_transitions", 2000);
        body.put("filter", Map.of());
        body.put("groups", groups);
        body.put("child_supplier_identifier", null);
        body.put("child_supplier_id", null);
        log.info("Requesting labels for {} Meesho order group(s)", groups.size());
        return post("/api/fulfillment/orders/reqDownloadLabelV2", body, PAGE_READY_TO_SHIP);
    }

    /**
     * A ready-to-ship grouping key is the order's id plus two trailing counters ({@code ..._FORWARD_60160859_1} style);
     * the label request names the order without them. Modelled on the panel's own request, where
     * {@code 356872800697892736_1_EXCHANGE_60160859_1_1} is sent with the sub order id {@code 356872800697892736_1_EXCHANGE_60160859}.
     */
    static String subOrderId(String groupingKey) {
        java.util.regex.Matcher m = TRAILING_COUNTERS.matcher(groupingKey);
        return m.matches() ? m.group(1) : groupingKey;
    }

    @Override
    public List<LabelRequest> getLabelRequests() {
        requireConfigured();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("supplier_id", Long.parseLong(supplierId));
        body.put("identifier", identifier);
        body.put("child_supplier_identifier", null);
        body.put("child_supplier_id", null);
        JsonNode data = post("/api/fulfillment/orders/fetchLabelDownloadHistory", body, PAGE_READY_TO_SHIP).path("data");
        List<LabelRequest> requests = new ArrayList<>();
        for (JsonNode node : data) {
            try {
                requests.add(mapper.treeToValue(node, LabelRequest.class));
            } catch (IOException e) {
                log.warn("Skipping unparseable Meesho label request: {}", e.getMessage());
            }
        }
        return requests;
    }

    @Override
    public byte[] downloadLabelPdf(String labelUrl) {
        HttpUrl url = labelUrl == null ? null : HttpUrl.parse(labelUrl);
        if (url == null || !labelLinkAllowed.test(url)) {
            throw new MeeshoApiException("Refusing to download a label from an unexpected address", 0);
        }
        // The link is signed, so no cookie or other login goes with it.
        try (Response response = client.newCall(new Request.Builder().url(url).get().build()).execute()) {
            if (!response.isSuccessful() || response.body() == null) {
                throw new MeeshoApiException("Label download failed: HTTP " + response.code(), response.code());
            }
            byte[] pdf = readLimited(response.body().byteStream());
            if (pdf.length < 5 || pdf[0] != '%' || pdf[1] != 'P' || pdf[2] != 'D' || pdf[3] != 'F') {
                throw new MeeshoApiException("Meesho returned something that is not a PDF (link expired?)", response.code());
            }
            return pdf;
        } catch (IOException e) {
            throw new MeeshoApiException("Label download failed: " + e.getMessage(), 0);
        }
    }

    private static byte[] readLimited(java.io.InputStream in) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[64 * 1024];
        int n;
        while ((n = in.read(buffer)) != -1) {
            out.write(buffer, 0, n);
            if (out.size() > MAX_LABEL_BYTES) {
                throw new IOException("label file is larger than " + (MAX_LABEL_BYTES / 1024 / 1024) + " MB");
            }
        }
        return out.toByteArray();
    }

    /** For tests only: widens which label links may be fetched (a stand-in server is not on googleapis.com). */
    public void allowLabelLinks(java.util.function.Predicate<HttpUrl> allowed) {
        this.labelLinkAllowed = allowed;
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

    private Map<String, Object> ordersBody(String cursor, int status, String type) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("enable_hold", true);
        body.put("supplier_details", supplierDetails());
        body.put("cursor", cursor);
        body.put("limit", PAGE_LIMIT);
        body.put("status", status);
        body.put("type", type);
        body.put("identifier", identifier);
        body.put("child_supplier_identifier", null);
        body.put("child_supplier_id", null);
        return body;
    }

    private JsonNode post(String path, Map<String, Object> body) {
        return post(path, body, PAGE_PENDING);
    }

    /** {@code panelPage} is the supplier-panel page the call is made from (sent as the referer, like the browser does). */
    private JsonNode post(String path, Map<String, Object> body, String panelPage) {
        try {
            Request.Builder request = new Request.Builder()
                    .url(baseUrl + path)
                    .header("accept", "application/json, text/plain, */*")
                    .header("client-type", "d-web")
                    .header("client-package-version", "1.0.7")
                    .header("identifier", identifier)
                    .header("origin", baseUrl)
                    .header("referer", baseUrl + "/panel/v3/new/fulfillment/" + identifier + "/orders/" + panelPage)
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
