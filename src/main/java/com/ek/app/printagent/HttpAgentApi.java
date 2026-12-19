package com.ek.app.printagent;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** Talks to {server}/api/agent over HTTPS. Only ever calls out; nothing listens on the seller's network. */
public class HttpAgentApi implements AgentApi {

    private final String base;
    private final String clientId;
    private final String clientSecret;
    private final HttpClient http = HttpClient.newBuilder().version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(15)).build();
    private final ObjectMapper json = new ObjectMapper();
    private volatile String bearer;

    public HttpAgentApi(String serverUrl, String clientId, String clientSecret) {
        this.base = serverUrl.replaceAll("/+$", "");
        this.clientId = clientId;
        this.clientSecret = clientSecret;
    }

    @Override
    public void signIn() {
        JsonNode r = send("POST", "/api/agent/token", Map.of("clientId", clientId, "clientSecret", clientSecret), false);
        bearer = "Bearer " + r.path("accessToken").asText();
    }

    @Override
    public Config config() {
        JsonNode c = send("GET", "/api/agent/config", null, true);
        return new Config(c.path("configVersion").asLong(), c.path("pollSeconds").asInt(15), c.path("gapSeconds").asInt(0), c.path("batchSize").asInt(10),
                c.path("printerName").isNull() ? null : c.path("printerName").asText(null), c.path("labelWidthMm").asInt(100), c.path("labelHeightMm").asInt(150),
                c.path("paused").asBoolean(false));
    }

    @Override
    public List<Label> poll(String hostname, String version, List<String> printers) {
        JsonNode r = send("POST", "/api/agent/poll", Map.of("hostname", hostname, "version", version, "printers", printers), true);
        List<Label> out = new ArrayList<>();
        for (JsonNode l : r.path("labels")) {
            out.add(new Label(l.path("id").asLong(), l.path("shipmentId").asText(null), l.path("kind").asText("SHIPMENT"), l.path("sku").asText(null),
                    Base64.getDecoder().decode(l.path("pdfBase64").asText())));
        }
        return out;
    }

    @Override
    public void result(long labelId, boolean ok, String error) {
        Map<String, Object> body = ok ? Map.of("ok", true) : Map.of("ok", false, "error", error == null ? "" : error);
        send("POST", "/api/agent/labels/" + labelId + "/result", body, true);
    }

    private JsonNode send(String method, String path, Object body, boolean auth) {
        try {
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(base + path)).timeout(Duration.ofSeconds(60)).header("Content-Type", "application/json");
            if (auth) {
                if (bearer == null) throw new Unauthorized("not signed in");
                b.header("Authorization", bearer);
            }
            b.method(method, body == null ? HttpRequest.BodyPublishers.noBody() : HttpRequest.BodyPublishers.ofString(json.writeValueAsString(body)));
            HttpResponse<String> r = http.send(b.build(), HttpResponse.BodyHandlers.ofString());
            if (r.statusCode() == 401) {
                throw new Unauthorized(auth ? "sign-in expired" : "the client id or secret was not accepted (or the app was removed in Tamqor)");
            }
            if (r.statusCode() == 429) {
                throw new IllegalStateException("Tamqor says too many attempts - waiting a minute");
            }
            if (r.statusCode() >= 300) {
                throw new IllegalStateException("Tamqor answered HTTP " + r.statusCode() + " for " + path + ": " + r.body().substring(0, Math.min(r.body().length(), 200)));
            }
            return r.body().isBlank() ? json.createObjectNode() : json.readTree(r.body());
        } catch (IOException e) {
            throw new IllegalStateException("could not reach Tamqor at " + base + " (" + (e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage()) + ")", e);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("interrupted", e);
        }
    }
}
