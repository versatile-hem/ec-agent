package com.ek.app.flipkart.listing.domain;

import java.io.IOException;
import java.time.Instant;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.extern.slf4j.Slf4j;
import okhttp3.Credentials;
import okhttp3.HttpUrl;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.Response;

/**
 * Obtains Flipkart access tokens with the client-credentials grant
 * ({@code flipkart.api.app-id} / {@code flipkart.api.app-secret}) and caches
 * them until shortly before expiry. If no app id is configured it falls back to
 * the static {@code flipkart.api.token}.
 */
@Component
@Slf4j
public class OAuthFlipkartTokenProvider implements FlipkartTokenProvider {

    private static final String TOKEN_PATH = "/oauth-service/oauth/token";
    private static final long REFRESH_MARGIN_SECONDS = 300;

    private final String baseUrl;
    private final String appId;
    private final String appSecret;
    private final String staticToken;
    private final OkHttpClient client = new OkHttpClient();
    private final ObjectMapper mapper = new ObjectMapper();

    private String cachedToken;
    private Instant cachedUntil = Instant.EPOCH;

    public OAuthFlipkartTokenProvider(
            @Value("${flipkart.api.base}") String baseUrl,
            @Value("${flipkart.api.app-id:}") String appId,
            @Value("${flipkart.api.app-secret:}") String appSecret,
            @Value("${flipkart.api.token:}") String staticToken) {
        this.baseUrl = baseUrl;
        this.appId = appId;
        this.appSecret = appSecret;
        this.staticToken = staticToken;
    }

    @Override
    public synchronized String getToken() {
        if (appId == null || appId.isBlank() || appSecret == null || appSecret.isBlank()) {
            return staticToken;
        }
        if (cachedToken != null && Instant.now().isBefore(cachedUntil)) {
            return cachedToken;
        }
        HttpUrl url = HttpUrl.parse(baseUrl + TOKEN_PATH).newBuilder()
                .addQueryParameter("grant_type", "client_credentials")
                .addQueryParameter("scope", "Seller_Api")
                .build();
        Request request = new Request.Builder()
                .url(url)
                .header("Authorization", Credentials.basic(appId, appSecret))
                .get()
                .build();

        try (Response response = client.newCall(request).execute()) {
            String body = response.body() == null ? "" : response.body().string();
            if (!response.isSuccessful()) {
                log.error("Flipkart token request failed: HTTP {}", response.code());
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "Flipkart token request failed with HTTP " + response.code());
            }
            JsonNode json = mapper.readTree(body);
            String token = json.path("access_token").asText("");
            if (token.isEmpty()) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                        "Flipkart token response did not contain an access_token");
            }
            long expiresIn = json.path("expires_in").asLong(3600);
            cachedToken = token;
            cachedUntil = Instant.now().plusSeconds(Math.max(0, expiresIn - REFRESH_MARGIN_SECONDS));
            return cachedToken;
        } catch (IOException e) {
            log.error("Flipkart token endpoint unreachable", e);
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Could not reach Flipkart token endpoint");
        }
    }
}
