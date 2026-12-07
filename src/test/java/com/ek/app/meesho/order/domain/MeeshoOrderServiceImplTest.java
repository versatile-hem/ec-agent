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

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            lastPath = ex.getRequestURI().getPath();
            lastCookie = ex.getRequestHeaders().getFirst("cookie");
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

    @Test
    void acceptHistoryReturnsTheDataArray() {
        responses.add("{\"data\":[{\"status\":\"POPUP_CLOSED\",\"processed_orders_count\":1}]}");
        var data = service("sid").getAcceptHistory();
        assertEquals(1, data.get(0).path("processed_orders_count").asInt());
        assertEquals("/api/fulfillment/orders/fetchPendingOrdersHistory", lastPath);
    }
}
