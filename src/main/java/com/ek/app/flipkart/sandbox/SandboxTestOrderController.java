package com.ek.app.flipkart.sandbox;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.fasterxml.jackson.databind.JsonNode;

/**
 * Creates test orders in the Flipkart sandbox so the fulfilment pipeline can be exercised
 * without touching real orders. Exists only when {@code flipkart.env=sandbox}.
 *
 * @see <a href="https://flipkart.github.io/fk-api-platform-docs/docs/mp-api_versioned/create-test-orders">Create test orders</a>
 */
@RestController
@RequestMapping("/api/flipkart/sandbox")
@ConditionalOnProperty(name = "flipkart.env", havingValue = "sandbox")
public class SandboxTestOrderController {

    private final SandboxTestOrderService service;

    public SandboxTestOrderController(SandboxTestOrderService service) {
        this.service = service;
    }

    /**
     * Body as documented by Flipkart: {@code shipmentType}, {@code locationId},
     * {@code orderItems[] {listingId, quantity, subItem{listingId}}}.
     */
    @PostMapping("/test-orders")
    public JsonNode createTestOrder(@RequestBody JsonNode body) {
        return service.createTestOrder(body);
    }
}
