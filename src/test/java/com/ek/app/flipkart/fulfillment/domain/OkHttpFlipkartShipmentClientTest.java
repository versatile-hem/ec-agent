package com.ek.app.flipkart.fulfillment.domain;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.ek.app.flipkart.fulfillment.dto.OperationResult;
import com.ek.app.flipkart.fulfillment.dto.PackRequest;
import com.ek.app.flipkart.fulfillment.dto.ShipmentInfo;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;

class OkHttpFlipkartShipmentClientTest {

    private static final String SEARCH_RESPONSE = """
            {"hasMore":true,"shipments":[{"shipmentId":"SH1","locationId":"LOC1","hold":false,
              "dispatchByDate":"2026-12-08T14:00:00.000+05:30","extra":"ignored",
              "subShipments":[{"subShipmentId":"SS-1","packages":[{"packageId":"P1","packageSku":"sku-a",
                 "dimensions":{"length":26,"breadth":23,"height":4,"weight":0.4}}]}],
              "orderItems":[{"orderItemId":"OI1","orderId":"OD1","sku":"sku-a","quantity":2,"status":"APPROVED"}]}]}""";

    private final ObjectMapper mapper = new ObjectMapper();
    private HttpServer server;
    private volatile String lastMethod;
    private volatile String lastUri;
    private volatile String lastAuth;
    private volatile String lastBody;
    private volatile int status = 200;
    private volatile byte[] response = new byte[0];
    private final java.util.Deque<byte[]> queued = new java.util.concurrent.ConcurrentLinkedDeque<>();
    private final List<String> requests = new java.util.concurrent.CopyOnWriteArrayList<>();

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            lastMethod = ex.getRequestMethod();
            lastUri = ex.getRequestURI().toString();
            lastAuth = ex.getRequestHeaders().getFirst("Authorization");
            lastBody = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            requests.add(lastMethod + " " + lastUri);
            byte[] out = queued.isEmpty() ? response : queued.poll();
            ex.sendResponseHeaders(status, out.length);
            ex.getResponseBody().write(out);
            ex.close();
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private OkHttpFlipkartShipmentClient client() {
        return new OkHttpFlipkartShipmentClient("http://127.0.0.1:" + server.getAddress().getPort(), () -> "tok");
    }

    private void respond(String json) {
        response = json.getBytes(StandardCharsets.UTF_8);
    }

    @Test
    void searchSendsPreDispatchFilterAndParsesShipments() throws Exception {
        respond(SEARCH_RESPONSE);

        List<ShipmentInfo> result = client().searchPreDispatch("APPROVED", 20);
        String approvedBody = lastBody;
        assertFalse(approvedBody.contains("dispatchAfterDate"));

        assertEquals("POST", lastMethod);
        assertEquals("/sellers/v3/shipments/filter/", lastUri);
        assertEquals("Bearer tok", lastAuth);
        JsonNode body = mapper.readTree(approvedBody);
        assertEquals("preDispatch", body.at("/filter/type").asText());
        assertEquals("APPROVED", body.at("/filter/states/0").asText());
        assertEquals(20, body.at("/pagination/pageSize").asInt());

        assertEquals(1, result.size());
        ShipmentInfo s = result.get(0);
        assertEquals("SH1", s.shipmentId());
        assertEquals("LOC1", s.locationId());
        assertFalse(s.isOnHold());
        assertEquals(2, s.orderItems().get(0).quantity());
        assertEquals("OD1", s.orderItems().get(0).orderId());
        assertEquals("SS-1", s.subShipments().get(0).subShipmentId());
        assertEquals(0, new BigDecimal("26").compareTo(s.subShipments().get(0).packages().get(0).dimensions().length()));
    }

    @Test
    void searchFollowsPaginationWithSellersPrefixedGetAndStopsAtMaxResults() {
        queued.add(("{\"hasMore\":true,\"nextPageUrl\":\"/v3/shipments/filter?next_token=abc\","
                + "\"shipments\":[{\"shipmentId\":\"A1\"},{\"shipmentId\":\"A2\"}]}").getBytes(StandardCharsets.UTF_8));
        queued.add("{\"hasMore\":true,\"nextPageUrl\":\"/v3/shipments/filter?next_token=def\",\"shipments\":[{\"shipmentId\":\"B1\"}]}"
                .getBytes(StandardCharsets.UTF_8));

        List<ShipmentInfo> result = client().searchPreDispatch("APPROVED", 3);

        assertEquals(List.of("A1", "A2", "B1"), result.stream().map(ShipmentInfo::shipmentId).toList());
        assertEquals(List.of("POST /sellers/v3/shipments/filter/", "GET /sellers/v3/shipments/filter?next_token=abc"), requests);
    }

    @Test
    void packSendsDocumentedBodyWithoutInvoiceNumberAndReadsProcessingStatus() throws Exception {
        respond("{\"shipments\":[{\"shipmentId\":\"SH1\",\"processingStatus\":\"SUCCESS\"}]}");
        PackRequest request = new PackRequest("SH1", "LOC1",
                List.of(new PackRequest.TaxItem("OI1", new BigDecimal("18"), 2)),
                List.of(new PackRequest.SubShipment("SS-1", new PackRequest.Dimensions(
                        new BigDecimal("26"), new BigDecimal("23"), new BigDecimal("4"), new BigDecimal("0.4")))),
                List.of(new PackRequest.Invoice("OD1", null, "2026-12-07")));

        OperationResult result = client().pack(request);

        assertTrue(result.success());
        assertEquals("/sellers/v3/shipments/labels", lastUri);
        JsonNode s = mapper.readTree(lastBody).at("/shipments/0");
        assertEquals("SH1", s.get("shipmentId").asText());
        assertEquals("LOC1", s.get("locationId").asText());
        assertEquals("OI1", s.at("/taxItems/0/orderItemId").asText());
        assertEquals(18, s.at("/taxItems/0/taxRate").asInt());
        assertEquals(2, s.at("/taxItems/0/quantity").asInt());
        assertEquals("SS-1", s.at("/subShipments/0/subShipmentId").asText());
        assertFalse(s.at("/subShipments/0").has("subShipment"));
        assertEquals(0.4, s.at("/subShipments/0/dimensions/weight").asDouble(), 0.0001);
        assertFalse(s.at("/subShipments/0/dimensions").has("width"));
        assertEquals("OD1", s.at("/invoices/0/orderId").asText());
        assertEquals("2026-12-07", s.at("/invoices/0/invoiceDate").asText());
        assertFalse(s.at("/invoices/0").has("invoiceNumber"));
    }

    @Test
    void readsPerShipmentStatusFieldFromCurrentDocs() {
        respond("{\"shipments\":[{\"shipmentId\":\"SH1\",\"status\":\"SUCCESS\"}]}");
        assertTrue(client().markReadyToDispatch("SH1", "LOC1").success());

        respond("{\"shipments\":[{\"shipmentId\":\"SH1\",\"status\":\"FAILURE\",\"errorCode\":\"X\"}]}");
        assertFalse(client().markReadyToDispatch("SH1", "LOC1").success());
    }

    @Test
    void packFailureInsideHttp200IsReportedWithErrorCode() {
        respond("{\"shipments\":[{\"shipmentId\":\"SH1\",\"processingStatus\":\"FAILURE\","
                + "\"errorCode\":\"ITEM_ON_HOLD\",\"errorMessage\":\"on hold\"}]}");

        OperationResult result = client().pack(new PackRequest("SH1", "L", List.of(), List.of(), List.of()));

        assertFalse(result.success());
        assertEquals("ITEM_ON_HOLD", result.errorCode());
        assertEquals("ITEM_ON_HOLD: on hold", result.describe());
    }

    @Test
    void downloadLabelIsAFirstTimeDownloadWithoutReprintAndReturnsPdfBytes() {
        response = "%PDF-1.6 fake".getBytes(StandardCharsets.UTF_8);

        byte[] bytes = client().downloadLabel("SH1");

        assertEquals("POST", lastMethod);
        assertEquals("/sellers/v3/shipments/SH1/labelOnly", lastUri);
        assertArrayEquals("%PDF-1.6 fake".getBytes(StandardCharsets.UTF_8), bytes);
    }

    @Test
    void downloadLabelRejectsNonPdfAndHttpErrors() {
        respond("{\"errors\":[]}");
        assertThrows(FlipkartApiException.class, () -> client().downloadLabel("SH1"));

        status = 500;
        FlipkartApiException e = assertThrows(FlipkartApiException.class, () -> client().downloadLabel("SH1"));
        assertEquals(500, e.getHttpStatus());
    }

    @Test
    void dispatchSendsShipmentIdsAndLocation() throws Exception {
        respond("{\"shipments\":[{\"shipmentId\":\"SH1\",\"processingStatus\":\"SUCCESS\"}]}");

        OperationResult result = client().markReadyToDispatch("SH1", "LOC1");

        assertTrue(result.success());
        assertEquals("/sellers/v3/shipments/dispatch", lastUri);
        JsonNode body = mapper.readTree(lastBody);
        assertEquals("SH1", body.at("/shipmentIds/0").asText());
        assertEquals("LOC1", body.get("locationId").asText());
    }

    @Test
    void dispatchWithNoMatchingEntryIsAFailure() {
        respond("{\"shipments\":[]}");
        OperationResult result = client().markReadyToDispatch("SH1", "LOC1");
        assertFalse(result.success());
        assertEquals("NO_RESULT", result.errorCode());
    }
}
