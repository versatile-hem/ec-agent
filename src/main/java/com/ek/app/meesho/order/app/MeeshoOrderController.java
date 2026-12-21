package com.ek.app.meesho.order.app;

import java.util.List;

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
import com.ek.app.meesho.order.dto.LabelRequest;
import com.ek.app.meesho.order.dto.PendingOrder;
import com.ek.app.meesho.order.dto.PendingOrdersResponse;
import com.ek.app.meesho.order.dto.RequestLabelsRequest;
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
    /** Accepted ("ready to ship") orders; the ones with {@code labelGenerated=false} are waiting for a label. */
    @GetMapping("/ready-to-ship")
    public PendingOrdersResponse readyToShip() {
        return orderService.getReadyToShipOrders();
    }

    /** Asks Meesho to generate labels for the given ready-to-ship orders (or all that have none). Acts on real orders. */
    @PostMapping("/labels")
    public JsonNode requestLabels(@RequestBody RequestLabelsRequest request) {
        boolean all = request != null && Boolean.TRUE.equals(request.all());
        List<String> keys = request == null || request.groupingKeys() == null ? List.of() : request.groupingKeys();
        if (!all && keys.isEmpty()) {
            throw new IllegalArgumentException("give groupingKeys to request labels for, or all=true for every order without a label");
        }
        List<PendingOrder> chosen = orderService.getReadyToShipOrders().orders().stream()
                .filter(PendingOrder::needsLabelRequest)
                .filter(o -> all || keys.contains(o.groupingKey()))
                .toList();
        if (chosen.isEmpty()) {
            throw new IllegalArgumentException("none of those orders is waiting for a label");
        }
        return orderService.requestLabels(chosen);
    }

    /** Meesho's label download history: each label request, its status and (when done) the PDF link. */
    @GetMapping("/labels/history")
    public List<LabelRequest> labelHistory() {
        return orderService.getLabelRequests();
    }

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
