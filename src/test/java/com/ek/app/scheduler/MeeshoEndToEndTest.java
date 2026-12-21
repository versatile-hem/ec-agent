package com.ek.app.scheduler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ek.app.meesho.order.domain.MeeshoOrderServiceImpl;
import com.ek.app.service.NotificationService;
import com.ek.app.service.PdfTrimTest;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

/**
 * The whole Meesho flow with the real service and scheduler talking over HTTP to a stand-in Meesho:
 * accept pending order -> it becomes ready to ship -> request its label -> label finishes -> PDF downloaded, saved and
 * handed to the (recording) printer, trimmed to the label. No real printer and no real Meesho.
 */
class MeeshoEndToEndTest {

    @TempDir
    Path labels;

    private HttpServer server;
    private final List<String> calls = new CopyOnWriteArrayList<>();
    private final List<String> bodies = new CopyOnWriteArrayList<>();
    private volatile boolean accepted;
    private volatile boolean labelRequested;
    private volatile boolean labelReady;
    private byte[] a4;

    private String base() {
        return "http://127.0.0.1:" + server.getAddress().getPort();
    }

    private void json(HttpExchange ex, String body) throws java.io.IOException {
        byte[] out = body.getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().add("Content-Type", "application/json");
        ex.sendResponseHeaders(200, out.length);
        ex.getResponseBody().write(out);
        ex.close();
    }

    private static String order(String key, boolean label) {
        return "{\"sub_order_num\":\"" + key.replaceAll("_FORWARD.*", "") + "\",\"order_num\":\"O1\",\"product_sku\":\"EK_X\",\"quantity\":1,"
                + "\"grouping_key\":\"" + key + "\",\"shipment_type\":\"forward\",\"label\":" + label + ",\"label_downloaded\":false}";
    }

    @BeforeEach
    void start() throws Exception {
        a4 = PdfTrimTest.a4WithBlocks(new float[] { 40, 520, 280, 300 });
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/files/label.pdf", ex -> {
            calls.add("GET /files/label.pdf cookie=" + ex.getRequestHeaders().getFirst("cookie"));
            ex.sendResponseHeaders(200, a4.length);
            ex.getResponseBody().write(a4);
            ex.close();
        });
        server.createContext("/api/fulfillment/orders", ex -> {
            String path = ex.getRequestURI().getPath();
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            calls.add("POST " + path);
            bodies.add(body);
            switch (path) {
                case "/api/fulfillment/orders" -> {
                    if (body.contains("\"type\":\"pending\"")) {
                        json(ex, accepted ? "{\"total_count\":0,\"data\":{\"subOrders\":[]}}"
                                : "{\"total_count\":1,\"cursor\":\"c\",\"data\":{\"subOrders\":[" + order("P1_1_FORWARD", false) + "]}}");
                    } else {
                        json(ex, accepted
                                ? "{\"total_count\":1,\"cursor\":\"c\",\"data\":{\"subOrders\":[" + order("P1_1_FORWARD_9_1", labelRequested) + "]}}"
                                : "{\"total_count\":0,\"data\":{\"subOrders\":[]}}");
                    }
                }
                case "/api/fulfillment/orders/reqPendingOrders" -> {
                    accepted = true;
                    json(ex, "{\"message\":\"ok\"}");
                }
                case "/api/fulfillment/orders/reqDownloadLabelV2" -> {
                    labelRequested = true;
                    json(ex, "{\"request_id\":\"3254945_l4zbc_REQ1\"}");
                }
                case "/api/fulfillment/orders/fetchLabelDownloadHistory" -> {
                    String entry = labelRequested
                            ? "{\"request_id\":\"3254945_l4zbc_REQ1\",\"status\":\"" + (labelReady ? "PROCESSED" : "PROCESSING") + "\",\"progress_percent\":"
                                    + (labelReady ? 100 : 30) + (labelReady ? ",\"label_url\":\"" + base() + "/files/label.pdf?sig=abc\"" : "")
                                    + ",\"success_suborder_count\":" + (labelReady ? 1 : 0) + ",\"total_suborder_count\":1}"
                            : "";
                    json(ex, "{\"data\":[" + entry + "],\"is_polling\":false,\"polling_time_ms\":10000}");
                }
                default -> {
                    ex.sendResponseHeaders(404, -1);
                    ex.close();
                }
            }
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private static class Recorder {
        final List<byte[]> jobs = new ArrayList<>();

        boolean print(byte[] pdf) {
            jobs.add(pdf);
            return true;
        }
    }

    @Test
    void pendingOrderIsAcceptedLabelledDownloadedSavedAndSentToThePrinterOnce() throws Exception {
        MeeshoOrderServiceImpl service = new MeeshoOrderServiceImpl(base(), "3254945", "l4zbc", "Shop", "sid", "");
        service.allowLabelLinks(u -> u.host().equals("127.0.0.1"));
        Recorder printer = new Recorder();
        var downloads = new MeeshoLabelDownloads(service, labels, printer::print);
        NotificationService mail = mock(NotificationService.class);
        MeeshoAgentScheduler agent = new MeeshoAgentScheduler(service, mail, Duration.ofMinutes(10), Duration.ofSeconds(15), 50, true, downloads);

        // run 1: accepts the pending order. It is not ready to ship until Meesho has moved it on.
        agent.run();
        assertTrue(accepted, "pending order accepted");
        assertTrue(calls.contains("POST /api/fulfillment/orders/reqPendingOrders"));

        // run 2: it is ready to ship without a label -> the label is requested.
        agent.run();
        assertTrue(labelRequested, "label requested for the ready-to-ship order");
        String labelBody = bodies.stream().filter(b -> b.contains("\"requested_status\":101")).findFirst().orElseThrow();
        assertTrue(labelBody.contains("\"grouping_key\":\"P1_1_FORWARD_9_1\"") && labelBody.contains("\"sub_order_ids\":[\"P1_1_FORWARD\"]"));
        assertEquals(0, printer.jobs.size(), "nothing to print while Meesho is still making the label");

        // run 3: Meesho has finished the label -> downloaded, saved, printed.
        labelReady = true;
        agent.run();
        assertEquals(1, printer.jobs.size(), "exactly one print job");
        try (PDDocument printed = PDDocument.load(printer.jobs.get(0))) {
            assertEquals(1, printed.getNumberOfPages());
            assertTrue(printed.getPage(0).getCropBox().getWidth() < 400, "the printer gets the label, not the whole A4 sheet");
        }
        try (var files = Files.walk(labels)) {
            List<Path> pdfs = files.filter(p -> p.toString().endsWith(".pdf")).toList();
            assertEquals(1, pdfs.size());
            assertTrue(pdfs.get(0).getFileName().toString().contains("REQ1"));
            try (PDDocument saved = PDDocument.load(pdfs.get(0).toFile())) {
                assertEquals(595, saved.getPage(0).getCropBox().getWidth(), 1, "saved copy is the untouched Meesho page");
            }
        }
        assertTrue(calls.stream().anyMatch(c -> c.startsWith("GET /files/label.pdf") && c.endsWith("cookie=null")),
                "the signed link is fetched without the Meesho login");

        // run 4: nothing new; nothing printed twice, no second label request.
        int requests = (int) calls.stream().filter(c -> c.endsWith("reqDownloadLabelV2")).count();
        agent.run();
        assertEquals(1, printer.jobs.size());
        assertEquals(requests, calls.stream().filter(c -> c.endsWith("reqDownloadLabelV2")).count());
        assertFalse(calls.stream().anyMatch(c -> c.contains("DOWNLOAD_LABEL_SHOULD_NOT_HAPPEN")));
        org.mockito.Mockito.verifyNoInteractions(mail);
    }
}
