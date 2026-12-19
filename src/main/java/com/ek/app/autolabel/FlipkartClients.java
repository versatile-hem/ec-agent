package com.ek.app.autolabel;

import java.util.concurrent.ConcurrentHashMap;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.ek.app.flipkart.fulfillment.domain.FlipkartShipmentClient;
import com.ek.app.flipkart.fulfillment.domain.OkHttpFlipkartShipmentClient;
import com.ek.app.flipkart.listing.domain.OAuthFlipkartTokenProvider;

/**
 * Builds a Flipkart client for one seller from that seller's own application id and secret. The access token is
 * cached inside each client, so a seller's polling does not ask Flipkart for a new token every few minutes.
 */
public interface FlipkartClients {

    FlipkartShipmentClient forCredentials(String appId, String appSecret);

    FlipkartShipmentClient forSeller(LabelSettings settings);

    @Component
    class Live implements FlipkartClients {
        private final String baseUrl;
        private final SecretBox box;
        private final ConcurrentHashMap<String, FlipkartShipmentClient> cache = new ConcurrentHashMap<>();

        public Live(@Value("${flipkart.api.base}") String baseUrl, SecretBox box) {
            this.baseUrl = baseUrl;
            this.box = box;
        }

        @Override
        public FlipkartShipmentClient forCredentials(String appId, String appSecret) {
            return new OkHttpFlipkartShipmentClient(baseUrl, new OAuthFlipkartTokenProvider(baseUrl, appId, appSecret, ""));
        }

        @Override
        public FlipkartShipmentClient forSeller(LabelSettings s) {
            if (s.getFlipkartAppId() == null || s.getFlipkartAppSecretEnc() == null) {
                throw new IllegalStateException("Flipkart is not connected");
            }
            String key = s.getAccountId() + "|" + s.getFlipkartAppId() + "|" + SecretBox.sha256Hex(s.getFlipkartAppSecretEnc());
            return cache.computeIfAbsent(key, k -> forCredentials(s.getFlipkartAppId(), box.decrypt(s.getFlipkartAppSecretEnc())));
        }
    }
}
