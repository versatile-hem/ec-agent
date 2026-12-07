package com.ek.app.meesho.order.app;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.ek.app.meesho.order.domain.MeeshoApiException;
import com.ek.app.meesho.order.domain.MeeshoOrderService;
import com.ek.app.meesho.order.dto.AcceptOrdersRequest;
import com.ek.app.meesho.order.dto.PendingOrdersResponse;
import com.fasterxml.jackson.databind.JsonNode;

@RestController
@RequestMapping("/api/meesho/orders")
public class MeeshoOrderController {

    private final MeeshoOrderService orderService;

    public MeeshoOrderController(MeeshoOrderService orderService) {
        this.orderService = orderService;
    }

    @GetMapping("/pending")
    public PendingOrdersResponse pending() {
        return orderService.getPendingOrders();
    }

    /** Accepts the given pending orders (or all with {@code all=true}). Acts on real orders. */
    @PostMapping("/accept")
    public JsonNode accept(@RequestBody AcceptOrdersRequest request) {
        return orderService.acceptOrders(request);
    }

    /** Progress of earlier accept requests. */
    @GetMapping("/accept/history")
    public JsonNode acceptHistory() {
        return orderService.getAcceptHistory();
    }

    @ExceptionHandler({IllegalArgumentException.class, IllegalStateException.class})
    ResponseEntity<String> badRequest(RuntimeException e) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(e.getMessage());
    }

    @ExceptionHandler(MeeshoApiException.class)
    ResponseEntity<String> upstreamFailure(MeeshoApiException e) {
        HttpStatus status = e.getHttpStatus() == 401 || e.getHttpStatus() == 403
                ? HttpStatus.UNAUTHORIZED : HttpStatus.BAD_GATEWAY;
        return ResponseEntity.status(status).body(e.getMessage());
    }
}
