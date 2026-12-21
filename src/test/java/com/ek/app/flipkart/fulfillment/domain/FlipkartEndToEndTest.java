package com.ek.app.flipkart.fulfillment.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ek.app.flipkart.listing.domain.FlipkartListingServiceImpl;
import com.ek.app.service.NotificationService;
import com.ek.app.service.PdfTrimTest;
import com.ek.app.service.PrinterService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * The whole Flipkart flow with the real HTTP client, listing lookup and fulfilment service talking to a stand-in
 * Flipkart: find approved shipments -> tax lookup -> pack -> download label -> print -> mark ready to dispatch.
 * The printer is a recording stand-in, so nothing physical prints.
 */
class FlipkartEndToEndTest {

    private static final ObjectMapper JSON = new ObjectMapper();

    @TempDir
    Path labelDir;

    private HttpServer server;
    private final List<String> calls = new CopyOnWriteArrayList<>();
    private final Map<String, String> state = new ConcurrentHashMap<>(); // shipmentId -> APPROVED | PACKED | READY
    private byte[] labelPdf;

    private static String shipment(int i, String sku) {
        return "{\"shipmentId\":\"SH" + i + "\",\"locationId\":\"LOC1\",\"hold\":false,"
                + "\"dispatchByDate\":\"2026-12-25T10:00:00+05:30\",\"dispatchAfterDate\":\"2026-12-01T00:00:00+05:30\","
                + "\"orderItems\":[{\"orderItemId\":\"OI" + i + "\",\"orderId\":\"OD" + i + "\",\"sku\":\"" + sku + "\",\"quantity\":1,\"status\":\"APPROVED\"}],"
                + "\"subShipments\":[{\"subShipmentId\":\"SS" + i + "\",\"packages\":[{\"packageId\":\"P" + i
                + "\",\"dimensions\":{\"length\":10,\"breadth\":8,\"height\":5,\"weight\":0.5}}]}]}";
    }

    private static final Map<String, String> SHIPMENTS = Map.of("SH1", shipment(1, "SKU-A"), "SH2", shipment(2, "SKU-B"), "SH3", shipment(3, "SKU-REFUSED"));

    private void reply(HttpExchange ex, int code, byte[] body, String type) throws java.io.IOException {
        ex.getResponseHeaders().add("Content-Type", type);
        ex.sendResponseHeaders(code, body.length);
        ex.getResponseBody().write(body);
        ex.close();
    }

    private void json(HttpExchange ex, String body) throws java.io.IOException {
        reply(ex, 200, body.getBytes(StandardCharsets.UTF_8), "application/json");
    }

    @BeforeEach
    void start() throws Exception {
        labelPdf = PdfTrimTest.a4WithBlocks(new float[] { 40, 520, 280, 300 });
        state.put("SH1", "APPROVED");
        state.put("SH2", "APPROVED");
        state.put("SH3", "APPROVED");
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", ex -> {
            String path = ex.getRequestURI().getPath();
            String raw = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            calls.add(ex.getRequestMethod() + " " + path + (raw.isEmpty() ? "" : " " + raw));
            JsonNode body = raw.startsWith("{") ? JSON.readTree(raw) : JSON.createObjectNode();
            if (path.startsWith("/oauth-service/oauth/token")) {
                json(ex, "{\"access_token\":\"faketoken\",\"expires_in\":3600}");
            } else if (path.startsWith("/sellers/v3/shipments/filter")) {
                String wanted = body.path("filter").path("states").path(0).asText();
                List<String> found = new ArrayList<>();
                state.forEach((id, st) -> {
                    if (st.equals(wanted)) {
                        found.add(SHIPMENTS.get(id));
                    }
                });
                found.sort(String::compareTo);
                json(ex, "{\"hasMore\":false,\"shipments\":[" + String.join(",", found) + "]}");
            } else if (path.equals("/sellers/listings/v3/details")) {
                StringBuilder available = new StringBuilder();
                for (JsonNode sku : body.path("sku_ids")) {
                    available.append(available.length() == 0 ? "" : ",").append("\"").append(sku.asText())
                            .append("\":{\"listing_id\":\"L\",\"tax\":{\"hsn\":\"1\",\"tax_code\":\"GST_18\"}}");
                }
                json(ex, "{\"available\":{" + available + "},\"unavailable\":[],\"invalid\":[]}");
            } else if (path.equals("/sellers/v3/shipments/labels")) {
                List<String> out = new ArrayList<>();
                for (JsonNode s : body.path("shipments")) {
                    String id = s.path("shipmentId").asText();
                    if (id.equals("SH3")) {
                        out.add("{\"shipmentId\":\"SH3\",\"status\":\"FAILURE\",\"errorCode\":\"INVALID_ITEM\",\"errorMessage\":\"item refused\"}");
                    } else {
                        state.put(id, "PACKED");
                        out.add("{\"shipmentId\":\"" + id + "\",\"status\":\"SUCCESS\"}");
                    }
                }
                json(ex, "{\"shipments\":[" + String.join(",", out) + "]}");
            } else if (path.endsWith("/labelOnly")) {
                reply(ex, 200, labelPdf, "application/pdf");
            } else if (path.equals("/sellers/v3/shipments/dispatch")) {
                List<String> out = new ArrayList<>();
                for (JsonNode id : body.path("shipmentIds")) {
                    state.put(id.asText(), "READY");
                    out.add("{\"shipmentId\":\"" + id.asText() + "\",\"status\":\"SUCCESS\"}");
                }
                json(ex, "{\"shipments\":[" + String.join(",", out) + "]}");
            } else {
                reply(ex, 404, "{}".getBytes(StandardCharsets.UTF_8), "application/json");
            }
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private ShipmentFulfillmentService agent(PrinterService printer, NotificationService mail) {
        String base = "http://127.0.0.1:" + server.getAddress().getPort();
        var shipments = new OkHttpFlipkartShipmentClient(base, () -> "faketoken");
        var listings = new FlipkartListingServiceImpl(base, () -> "faketoken");
        return new ShipmentFulfillmentService(shipments, listings, printer, mail, 10, true, 1, 0, labelDir.toString());
    }

    @Test
    void approvedShipmentsArePackedLabelledPrintedTogetherAndOnlyThenMarkedReady() throws Exception {
        PrinterService printer = mock(PrinterService.class);
        List<List<byte[]>> jobs = new ArrayList<>();
        when(printer.printPdfs(anyList())).thenAnswer(inv -> {
            jobs.add(inv.getArgument(0));
            return true;
        });
        NotificationService mail = mock(NotificationService.class);

        var summary = agent(printer, mail).runOnce();

        assertEquals(2, summary.packed(), "SH1 and SH2 packed");
        assertEquals(2, summary.dispatched());
        assertEquals(1, summary.failed(), "SH3 was refused by Flipkart");
        assertEquals("READY", state.get("SH1"));
        assertEquals("READY", state.get("SH2"));
        assertEquals("APPROVED", state.get("SH3"), "the refused one is left alone");

        assertEquals(1, jobs.size(), "both labels go to the printer as ONE print job");
        assertEquals(2, jobs.get(0).size());
        assertTrue(new String(jobs.get(0).get(0), StandardCharsets.ISO_8859_1).startsWith("%PDF"));

        int firstDispatch = indexOf("POST /sellers/v3/shipments/dispatch");
        int lastLabel = calls.lastIndexOf(calls.stream().filter(c -> c.contains("/labelOnly")).reduce((a, b) -> b).orElseThrow());
        assertTrue(indexOf("POST /sellers/v3/shipments/labels") < indexOf("/labelOnly"), "pack before label download");
        assertTrue(lastLabel < firstDispatch, "all labels are downloaded (and printed) before anything is dispatched");

        try (var files = Files.walk(labelDir)) {
            assertEquals(2, files.filter(p -> p.toString().endsWith(".pdf")).count(), "label copies kept on disk");
        }
    }

    @Test
    void ifThePrinterRefusesNothingIsMarkedReadyAndTheLabelsStayForTheNextRun() {
        PrinterService printer = mock(PrinterService.class);
        when(printer.printPdfs(anyList())).thenReturn(false);

        var summary = agent(printer, mock(NotificationService.class)).runOnce();

        assertEquals(0, summary.dispatched());
        assertFalse(calls.stream().anyMatch(c -> c.contains("/sellers/v3/shipments/dispatch")), "no dispatch call at all");
        assertEquals("PACKED", state.get("SH1"));
        assertEquals("PACKED", state.get("SH2"));

        // printer comes back: the next run resumes the packed shipments, prints and dispatches them
        PrinterService working = mock(PrinterService.class);
        when(working.printPdfs(anyList())).thenReturn(true);
        agent(working, mock(NotificationService.class)).runOnce();
        assertEquals("READY", state.get("SH1"));
        assertEquals("READY", state.get("SH2"));
    }

    private int indexOf(String part) {
        for (int i = 0; i < calls.size(); i++) {
            if (calls.get(i).contains(part)) {
                return i;
            }
        }
        return -1;
    }
}
