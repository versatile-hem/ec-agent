package com.ek.app.meesho.order.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.ek.app.meesho.order.dto.AcceptOrdersRequest;
import com.ek.app.meesho.order.dto.PendingOrder;
import com.ek.app.meesho.order.dto.PendingOrdersResponse;
import com.sun.net.httpserver.HttpServer;

class MeeshoOrderServiceImplTest {

    private static final String PAGE1 = """
            {"total_count":2,"cursor":"C1","label_not_downloaded_count":1,
             "data":{"subOrders":[{"sub_order_num":"A_1","order_num":"A","product_sku":"SKU1","name":"Thing",
               "quantity":2,"created_iso":"2026-12-07T20:47:01+0530","expected_dispatch_date_iso":"2026-12-08",
               "sla_status":"breaching_soon","label":false,"label_downloaded":false,
               "delivery":{"customer":"secret"},"unknown":1}]}}""";
    private static final String PAGE2 = """
            {"total_count":2,"cursor":"C2","label_not_downloaded_count":1,
             "data":{"subOrders":[{"sub_order_num":"B_1","order_num":"B","product_sku":"SKU2","quantity":1}]}}""";

    private HttpServer server;
    private volatile int status = 200;
    private final java.util.Deque<String> responses = new java.util.concurrent.ConcurrentLinkedDeque<>();
    private final List<String> bodies = new CopyOnWriteArrayList<>();
    private volatile String lastCookie;
    private volatile String lastPath;
    private volatile String lastReferer;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            lastPath = ex.getRequestURI().getPath();
            lastCookie = ex.getRequestHeaders().getFirst("cookie");
            lastReferer = ex.getRequestHeaders().getFirst("referer");
            bodies.add(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] out = responses.pollFirst().getBytes(StandardCharsets.UTF_8);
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

    private MeeshoOrderServiceImpl service(String cookie) {
        return new MeeshoOrderServiceImpl("http://127.0.0.1:" + server.getAddress().getPort(),
                "3254945", "l4zbc", "Shop", cookie, "");
    }

    @Test
    void readsAllPagesFollowingTheCursorAndDoesNotExposeDeliveryDetails() {
        responses.add(PAGE1);
        responses.add(PAGE2);

        PendingOrdersResponse r = service("sid123").getPendingOrders();

        assertEquals(2, r.totalCount());
        assertEquals(1, r.labelNotDownloadedCount());
        assertEquals(List.of("A_1", "B_1"), r.orders().stream().map(o -> o.subOrderNum()).toList());
        assertEquals("SKU1", r.orders().get(0).productSku());
        assertEquals(2, r.orders().get(0).quantity());
        assertEquals("2026-12-08", r.orders().get(0).expectedDispatchDate());
        assertFalse(r.toString().contains("secret"));
        assertEquals("/api/fulfillment/orders", lastPath);
        assertTrue(bodies.get(0).contains("\"cursor\":null"));
        assertTrue(bodies.get(1).contains("\"cursor\":\"C1\""));
        assertTrue(bodies.get(0).contains("\"type\":\"pending\"") && bodies.get(0).contains("\"status\":1"));
        assertEquals("connect.sid=sid123; s_id=3254945; current_az_identifier=l4zbc", lastCookie);
    }

    @Test
    void expiredSessionGivesAClearError() {
        status = 401;
        responses.add("{}");
        MeeshoApiException e = assertThrows(MeeshoApiException.class, () -> service("sid").getPendingOrders());
        assertTrue(e.getMessage().contains("refresh meesho.session-cookie"));
    }

    @Test
    void htmlInsteadOfJsonIsReportedAsExpiredOrBlocked() {
        responses.add("<html>Access Denied</html>");
        MeeshoApiException e = assertThrows(MeeshoApiException.class, () -> service("sid").getPendingOrders());
        assertTrue(e.getMessage().contains("did not return JSON"));
    }

    @Test
    void notConfiguredFailsBeforeAnyRequest() {
        assertThrows(IllegalStateException.class, () -> service("").getPendingOrders());
        assertTrue(bodies.isEmpty());
    }

    @Test
    void acceptSendsTheGivenGroupsWithTheReadyToShipTransition() {
        responses.add("{\"request_id\":\"R1\"}");

        var result = service("sid").acceptOrders(new AcceptOrdersRequest(List.of("A_1_FORWARD"), null));

        assertEquals("R1", result.path("request_id").asText());
        assertEquals("/api/fulfillment/orders/reqPendingOrders", lastPath);
        String b = bodies.get(0);
        assertTrue(b.contains("\"current_status\":1") && b.contains("\"requested_status\":3"));
        assertTrue(b.contains("\"include_all\":false") && b.contains("\"max_transitions\":2000"));
        assertTrue(b.contains("\"groups\":[{\"grouping_key\":\"A_1_FORWARD\",\"sub_order_ids\":[\"A_1_FORWARD\"],\"shipment_type\":\"forward\"}]"));
    }

    @Test
    void acceptAllUsesTheCurrentPendingList() {
        responses.add("{\"total_count\":1,\"cursor\":\"\",\"data\":{\"subOrders\":[{\"sub_order_num\":\"A_1\","
                + "\"grouping_key\":\"A_1_FORWARD\",\"shipment_type\":\"forward\"}]}}");
        responses.add("{\"request_id\":\"R2\"}");

        service("sid").acceptOrders(new AcceptOrdersRequest(null, true));

        assertTrue(bodies.get(1).contains("\"grouping_key\":\"A_1_FORWARD\""));
    }

    @Test
    void emptyAcceptRequestIsRefusedWithoutCallingMeesho() {
        assertThrows(IllegalArgumentException.class, () -> service("sid").acceptOrders(new AcceptOrdersRequest(List.of(), null)));
        assertThrows(IllegalArgumentException.class, () -> service("sid").acceptOrders(new AcceptOrdersRequest(null, false)));
        assertTrue(bodies.isEmpty());
    }

    private static PendingOrder readyOrder(String groupingKey, String type, boolean label) {
        return new PendingOrder("S", "O", "sku", "p", "n", "v", 1, null, null, null, groupingKey, type, label, false, false, false, false);
    }

    @Test
    void readyToShipListUsesTheReadyToShipStatusAndPage() {
        responses.add("{\"total_count\":2,\"cursor\":\"\",\"data\":{\"subOrders\":["
                + "{\"sub_order_num\":\"A_1\",\"grouping_key\":\"A_1_FORWARD_9_1\",\"shipment_type\":\"forward\",\"label\":false,\"label_downloaded\":false},"
                + "{\"sub_order_num\":\"B_1\",\"grouping_key\":\"B_1_FORWARD_9_1\",\"shipment_type\":\"forward\",\"label\":true},"
                + "{\"sub_order_num\":\"C_1\",\"grouping_key\":\"C_1_FORWARD_9_1\",\"shipment_type\":\"forward\",\"label\":false,\"auto_retrying_label_generation\":true}]}}");

        PendingOrdersResponse r = service("sid").getReadyToShipOrders();

        assertEquals("/api/fulfillment/orders", lastPath);
        assertTrue(bodies.get(0).contains("\"status\":3") && bodies.get(0).contains("\"type\":\"ready_to_ship\""));
        assertTrue(lastReferer.endsWith("/orders/ready-to-ship"));
        assertEquals(List.of("A_1_FORWARD_9_1"), r.orders().stream().filter(PendingOrder::needsLabelRequest).map(PendingOrder::groupingKey).toList(),
                "only the order without a label and not being retried by Meesho needs a request");
    }

    @Test
    void pendingListStillUsesStatusOneAndThePendingPage() {
        responses.add("{\"total_count\":0,\"cursor\":\"\",\"data\":{\"subOrders\":[]}}");
        service("sid").getPendingOrders();
        assertTrue(bodies.get(0).contains("\"status\":1") && bodies.get(0).contains("\"type\":\"pending\""));
        assertTrue(lastReferer.endsWith("/orders/pending"));
    }

    @Test
    void labelRequestSendsTheOrderWithoutItsTrailingCountersLikeThePanelDoes() {
        responses.add("{\"request_id\":\"L1\"}");

        var result = service("sid").requestLabels(List.of(
                readyOrder("356872800697892736_1_EXCHANGE_60160859_1_1", "exchange", false),
                readyOrder("111_1_FORWARD_5_1", "FORWARD", false)));

        assertEquals("L1", result.path("request_id").asText());
        assertEquals("/api/fulfillment/orders/reqDownloadLabelV2", lastPath);
        assertTrue(lastReferer.endsWith("/orders/ready-to-ship"));
        String b = bodies.get(0);
        assertTrue(b.contains("\"current_status\":1") && b.contains("\"requested_status\":101"), b);
        assertTrue(b.contains("\"include_all\":false") && b.contains("\"max_transitions\":2000"), b);
        assertTrue(b.contains("{\"grouping_key\":\"356872800697892736_1_EXCHANGE_60160859_1_1\","
                + "\"sub_order_ids\":[\"356872800697892736_1_EXCHANGE_60160859\"],\"shipment_type\":\"exchange\"}"), b);
        assertTrue(b.contains("{\"grouping_key\":\"111_1_FORWARD_5_1\",\"sub_order_ids\":[\"111_1_FORWARD\"],\"shipment_type\":\"forward\"}"), b);
        assertTrue(b.contains("\"supplier_details\":{\"id\":3254945,\"identifier\":\"l4zbc\",\"name\":\"Shop\"}"), b);
    }

    @Test
    void subOrderIdOnlyDropsTwoTrailingNumbers() {
        assertEquals("A_1_FORWARD", MeeshoOrderServiceImpl.subOrderId("A_1_FORWARD_60160859_1"));
        assertEquals("A_1_FORWARD", MeeshoOrderServiceImpl.subOrderId("A_1_FORWARD"), "a pending key is already the order id");
        assertEquals("A_1_EXCHANGE_7", MeeshoOrderServiceImpl.subOrderId("A_1_EXCHANGE_7_1_1"));
    }

    @Test
    void emptyLabelRequestIsRefusedWithoutCallingMeesho() {
        assertThrows(IllegalArgumentException.class, () -> service("sid").requestLabels(List.of()));
        assertTrue(bodies.isEmpty());
    }

    @Test
    void expiredSessionOnALabelRequestGivesTheSameClearError() {
        status = 401;
        responses.add("{}");
        var e = assertThrows(MeeshoApiException.class, () -> service("sid").requestLabels(List.of(readyOrder("A_1_FORWARD_9_1", "forward", false))));
        assertTrue(e.getMessage().contains("session"));
    }

    private static final String HISTORY = """
            {"data":[
             {"request_id":"3254945_l4zbc_aaa","status":"PROCESSED","status_message":"Processing Completed","progress_percent":100,
              "label_url":"https://storage.googleapis.com/bucket/labels.pdf?X-Goog-Signature=abc","success_suborder_count":1,
              "total_suborder_count":1,"requested_at_msg":"Requested on 20 Dec 2026, 09:28 AM","unknown":true},
             {"request_id":"3254945_l4zbc_bbb","status":"PROCESSING","progress_percent":40,"total_suborder_count":3},
             {"request_id":"3254945_l4zbc_ccc","status":"FAILED","status_message":"Could not generate"}],
             "is_polling":false,"polling_time_ms":10000}""";

    @Test
    void labelHistoryReadsEachRequestAndKnowsWhichAreReadyOrFailed() {
        responses.add(HISTORY);

        List<com.ek.app.meesho.order.dto.LabelRequest> r = service("sid").getLabelRequests();

        assertEquals("/api/fulfillment/orders/fetchLabelDownloadHistory", lastPath);
        assertTrue(lastReferer.endsWith("/orders/ready-to-ship"));
        assertTrue(bodies.get(0).contains("\"supplier_id\":3254945") && bodies.get(0).contains("\"identifier\":\"l4zbc\""));
        assertEquals(3, r.size());
        assertTrue(r.get(0).isReady() && !r.get(0).isFailed());
        assertEquals(1, r.get(0).successCount());
        assertTrue(!r.get(1).isReady() && !r.get(1).isFailed(), "still processing");
        assertTrue(r.get(2).isFailed() && !r.get(2).isReady());
    }

    @Test
    void aProcessedRequestWithNothingSucceededIsNotReady() {
        var none = new com.ek.app.meesho.order.dto.LabelRequest("x", "PROCESSED", null, 100, "https://storage.googleapis.com/a.pdf", 0, 2, null);
        assertFalse(none.isReady());
    }

    @Test
    void aRequestAlreadyOpenedInThePanelIsStillReady() {
        var opened = new com.ek.app.meesho.order.dto.LabelRequest("x", "DOWNLOADED", null, 100, "https://storage.googleapis.com/a.pdf", 1, 1, null);
        assertTrue(opened.isReady());
    }

    private MeeshoOrderServiceImpl localDownloads() {
        MeeshoOrderServiceImpl s = service("sid");
        s.allowLabelLinks(u -> u.host().equals("127.0.0.1"));
        return s;
    }

    @Test
    void downloadReturnsThePdfAndSendsNoLoginWithTheSignedLink() {
        responses.add("%PDF-1.4 fake label");
        byte[] pdf = localDownloads().downloadLabelPdf("http://127.0.0.1:" + server.getAddress().getPort() + "/labels.pdf?X-Goog-Signature=abc");
        assertEquals("%PDF-1.4 fake label", new String(pdf, StandardCharsets.UTF_8));
        assertEquals("/labels.pdf", lastPath);
        assertEquals(null, lastCookie, "the signed link must not carry the Meesho session");
    }

    @Test
    void downloadRefusesLinksOutsideGoogleCloudStorageWithoutCallingAnything() {
        var s = service("sid");
        assertThrows(MeeshoApiException.class, () -> s.downloadLabelPdf("https://evil.example.com/labels.pdf"));
        assertThrows(MeeshoApiException.class, () -> s.downloadLabelPdf("http://storage.googleapis.com/labels.pdf"), "plain http is refused");
        assertThrows(MeeshoApiException.class, () -> s.downloadLabelPdf("not a link"));
        assertThrows(MeeshoApiException.class, () -> s.downloadLabelPdf(null));
        assertTrue(bodies.isEmpty());
    }

    @Test
    void downloadRejectsAnExpiredLinkAndAnythingThatIsNotAPdf() {
        responses.add("<html>link expired</html>");
        var e = assertThrows(MeeshoApiException.class, () -> localDownloads().downloadLabelPdf("http://127.0.0.1:" + server.getAddress().getPort() + "/a.pdf"));
        assertTrue(e.getMessage().contains("not a PDF"));
        status = 403;
        responses.add("denied");
        var e2 = assertThrows(MeeshoApiException.class, () -> localDownloads().downloadLabelPdf("http://127.0.0.1:" + server.getAddress().getPort() + "/a.pdf"));
        assertTrue(e2.getMessage().contains("403"));
    }

    @Test
    void acceptHistoryReturnsTheDataArray() {
        responses.add("{\"data\":[{\"status\":\"POPUP_CLOSED\",\"processed_orders_count\":1}]}");
        var data = service("sid").getAcceptHistory();
        assertEquals(1, data.get(0).path("processed_orders_count").asInt());
        assertEquals("/api/fulfillment/orders/fetchPendingOrdersHistory", lastPath);
    }
}
