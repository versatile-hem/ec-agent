package com.ek.app.flipkart.listing.domain;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.IntStream;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import com.ek.app.flipkart.listing.dto.ListingDetailsResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;

class FlipkartListingServiceImplTest {

    private static final String SAMPLE = """
            {"available":{"SKU-1":{"listing_id":"LST1","product_title":"Potty Seat",
              "price":{"mrp":999,"flipkart_selling_price":499.5,"currency":"INR"},
              "tax":{"hsn":"3924","tax_code":"GST_12"},"listing_status":"ACTIVE",
              "locations":[{"id":"loc1","status":"ENABLED","inventory":7}],
              "some_new_field":"ignored","orders_to_be_fulfilled":3},
             "orders_to_be_fulfilled":0},
             "unavailable":["SKU-2"],"invalid":["BAD"]}""";

    private final ObjectMapper mapper = new ObjectMapper();
    private final List<String> authHeaders = new CopyOnWriteArrayList<>();
    private final List<List<String>> receivedBatches = new CopyOnWriteArrayList<>();
    private HttpServer server;
    private int status = 200;
    private String responseBody = SAMPLE;

    @BeforeEach
    void start() throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/sellers/listings/v3/details", ex -> {
            authHeaders.add(ex.getRequestHeaders().getFirst("Authorization"));
            String body = new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8);
            receivedBatches.add(toList(mapper.readTree(body).get("sku_ids")));
            byte[] out = responseBody.getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(status, out.length);
            ex.getResponseBody().write(out);
            ex.close();
        });
        server.start();
    }

    private static List<String> toList(com.fasterxml.jackson.databind.JsonNode arr) {
        List<String> l = new ArrayList<>();
        arr.forEach(n -> l.add(n.asText()));
        return l;
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    private FlipkartListingServiceImpl service(String token) {
        return new FlipkartListingServiceImpl("http://127.0.0.1:" + server.getAddress().getPort(), () -> token);
    }

    @Test
    void parsesAvailableUnavailableAndInvalid() {
        ListingDetailsResponse r = service("tok").getListingDetails(List.of("SKU-1", "SKU-2", "BAD"));

        assertEquals(List.of("Bearer tok"), authHeaders);
        assertEquals(1, r.available().size());
        var d = r.available().get("SKU-1");
        assertEquals("LST1", d.listingId());
        assertEquals("499.5", d.price().flipkartSellingPrice().toPlainString());
        assertEquals("3924", d.tax().hsn());
        assertEquals(7, d.locations().get(0).inventory());
        assertEquals(3, d.ordersToBeFulfilled());
        assertEquals(List.of("SKU-2"), r.unavailable());
        assertEquals(List.of("BAD"), r.invalid());
    }

    @Test
    void readsSellingPriceFromLiveApiFieldName() {
        responseBody = "{\"available\":{\"S\":{\"price\":{\"mrp\":259,\"selling_price\":136,\"currency\":\"INR\"}}}}";
        var d = service("tok").getListingDetails(List.of("S")).available().get("S");
        assertEquals("136", d.price().flipkartSellingPrice().toPlainString());
    }

    @Test
    void batchesInTensAndDeduplicates() {
        List<String> skus = new ArrayList<>(IntStream.rangeClosed(1, 23).mapToObj(i -> "S" + i).toList());
        skus.add("S1");
        skus.add("  ");

        service("tok").getListingDetails(skus);

        assertEquals(3, receivedBatches.size());
        assertEquals(10, receivedBatches.get(0).size());
        assertEquals(10, receivedBatches.get(1).size());
        assertEquals(3, receivedBatches.get(2).size());
    }

    @Test
    void upstreamErrorsAreMapped() {
        status = 401;
        responseBody = "{\"errors\":[{\"description\":\"nope\"}]}";
        var ex = assertThrows(ResponseStatusException.class, () -> service("tok").getListingDetails(List.of("A")));
        assertEquals(502, ex.getStatusCode().value());
        assertTrue(ex.getReason().contains("nope"));

        status = 400;
        ex = assertThrows(ResponseStatusException.class, () -> service("tok").getListingDetails(List.of("A")));
        assertEquals(400, ex.getStatusCode().value());
    }

    @Test
    void rejectsEmptyInputAndMissingToken() {
        assertThrows(IllegalArgumentException.class, () -> service("tok").getListingDetails(List.of(" ")));
        var ex = assertThrows(ResponseStatusException.class, () -> service("").getListingDetails(List.of("A")));
        assertEquals(503, ex.getStatusCode().value());
    }
}
