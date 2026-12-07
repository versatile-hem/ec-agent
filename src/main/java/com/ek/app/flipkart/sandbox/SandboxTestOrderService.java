package com.ek.app.flipkart.sandbox;

import java.io.IOException;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import com.ek.app.flipkart.listing.domain.FlipkartTokenProvider;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.extern.slf4j.Slf4j;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/** {@code POST /sellers/orders/sandbox/test_orders} - sandbox only. */
@Service
@ConditionalOnProperty(name = "flipkart.env", havingValue = "sandbox")
@Slf4j
public class SandboxTestOrderService {

    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");

    private final String baseUrl;
    private final FlipkartTokenProvider tokenProvider;
    private final OkHttpClient client = new OkHttpClient();
    private final ObjectMapper mapper = new ObjectMapper();

    public SandboxTestOrderService(
            @Value("${flipkart.api.base}") String baseUrl,
            FlipkartTokenProvider tokenProvider) {
        this.baseUrl = baseUrl;
        this.tokenProvider = tokenProvider;
    }

    public JsonNode createTestOrder(JsonNode body) {
        String token = tokenProvider.getToken();
        if (token == null || token.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Flipkart sandbox credentials are not configured (FLIPKART_SANDBOX_APP_ID/FLIPKART_SANDBOX_APP_SECRET)");
        }
        try {
            Request request = new Request.Builder()
                    .url(baseUrl + "/sellers/orders/sandbox/test_orders")
                    .header("Authorization", "Bearer " + token)
                    .post(RequestBody.create(mapper.writeValueAsString(body), JSON))
                    .build();
            try (Response response = client.newCall(request).execute()) {
                String text = response.body() == null ? "" : response.body().string();
                if (!response.isSuccessful()) {
                    log.error("Sandbox test order failed: {} {}", response.code(), text);
                    HttpStatus status = response.code() == 400 ? HttpStatus.BAD_REQUEST : HttpStatus.BAD_GATEWAY;
                    throw new ResponseStatusException(status,
                            "Flipkart sandbox test order failed with HTTP " + response.code());
                }
                return mapper.readTree(text);
            }
        } catch (IOException e) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not reach Flipkart sandbox");
        }
    }
}
