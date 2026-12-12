package com.ek.app.flipkart;

import java.io.IOException;
import java.time.Instant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.extern.slf4j.Slf4j;
import okhttp3.Credentials;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Supplies a Flipkart Seller API access token.
 *
 * Order of preference:
 *  1. flipkart.api.token (a fixed token you paste in) - handy for quick tests
 *  2. OAuth client-credentials using flipkart.app.id / flipkart.app.secret,
 *     cached until shortly before it expires.
 */
@Service
@Slf4j
public class FlipkartAuthService {

    @Value("${flipkart.api.base}")
    private String baseUrl;

    @Value("${flipkart.api.token:}")
    private String staticToken;

    @Value("${flipkart.app.id:}")
    private String appId;

    @Value("${flipkart.app.secret:}")
    private String appSecret;

    private final OkHttpClient client = new OkHttpClient();
    private final ObjectMapper mapper = new ObjectMapper();

    private String cachedToken;
    private Instant expiresAt = Instant.EPOCH;

    public synchronized String getToken() throws IOException {
        if (staticToken != null && !staticToken.isBlank()) {
            return staticToken.trim();
        }
        if (cachedToken != null && Instant.now().isBefore(expiresAt)) {
            return cachedToken;
        }
        if (appId == null || appId.isBlank() || appSecret == null || appSecret.isBlank()) {
            throw new IllegalStateException(
                    "No Flipkart credentials: set FLIPKART_TOKEN, or FLIPKART_APP_ID and FLIPKART_APP_SECRET");
        }

        String url = baseUrl + "/oauth-service/oauth/token?grant_type=client_credentials&scope=Seller_Api";
        Request req = new Request.Builder()
                .url(url)
                .header("Authorization", Credentials.basic(appId.trim(), appSecret.trim()))
                .get()
                .build();

        try (Response resp = client.newCall(req).execute()) {
            String body = resp.body() == null ? "" : resp.body().string();
            if (!resp.isSuccessful()) {
                throw new IOException("Flipkart token request failed: HTTP " + resp.code() + " " + body);
            }
            JsonNode json = mapper.readTree(body);
            String token = json.path("access_token").asText(null);
            if (token == null || token.isBlank()) {
                throw new IOException("Flipkart token response had no access_token");
            }
            long expiresIn = json.path("expires_in").asLong(3600);
            cachedToken = token;
            // refresh 5 minutes early
            expiresAt = Instant.now().plusSeconds(Math.max(60, expiresIn - 300));
            log.info("Fetched new Flipkart access token, valid ~{} s", expiresIn);
            return cachedToken;
        }
    }
}
