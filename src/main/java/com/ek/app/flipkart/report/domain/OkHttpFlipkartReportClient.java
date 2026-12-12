package com.ek.app.flipkart.report.domain;

import java.io.IOException;
import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.ek.app.flipkart.fulfillment.domain.FlipkartApiException;
import com.ek.app.flipkart.listing.domain.FlipkartTokenProvider;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.extern.slf4j.Slf4j;
import okhttp3.HttpUrl;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

@Component
@Slf4j
public class OkHttpFlipkartReportClient implements FlipkartReportClient {

    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");

    private final String baseUrl;
    private final FlipkartTokenProvider tokenProvider;
    private final OkHttpClient client = new OkHttpClient();
    private final ObjectMapper mapper = new ObjectMapper();

    public OkHttpFlipkartReportClient(@Value("${flipkart.api.base}") String baseUrl, FlipkartTokenProvider tokenProvider) {
        this.baseUrl = baseUrl;
        this.tokenProvider = tokenProvider;
    }

    @Override
    public String trigger(String reportType, LocalDate from, LocalDate to) {
        Map<String, Object> body = Map.of(
                "correlation_id", UUID.randomUUID().toString(),
                "parameters", Map.of("from_date", from.toString(), "to_date", to.toString()));
        String id = readJson(call("/reports/" + reportType, body)).path("report_id").asText("");
        if (id.isBlank()) {
            throw new FlipkartApiException("Flipkart did not return a report_id for " + reportType, 200);
        }
        return id;
    }

    @Override
    public ReportDetail detail(String reportId) {
        JsonNode json = readJson(call("/reports/" + reportId + "/detail", null));
        return new ReportDetail(reportId, json.path("status").asText(""),
                json.path("location").asText(null), json.path("metadata").path("expiry").asText(null));
    }

    @Override
    public DownloadedReport download(String location) {
        HttpUrl url = HttpUrl.parse(location);
        if (url == null) {
            throw new FlipkartApiException("Flipkart returned an invalid report location", 200);
        }
        Request.Builder builder = new Request.Builder().url(url).get();
        HttpUrl base = HttpUrl.parse(baseUrl);
        if (base != null && base.host().equals(url.host())) { // never send our token to another host
            builder.header("Authorization", "Bearer " + tokenProvider.getToken());
        }
        try (Response response = client.newCall(builder.build()).execute()) {
            byte[] bytes = response.body() == null ? new byte[0] : response.body().bytes();
            if (!response.isSuccessful()) {
                throw new FlipkartApiException("Report download failed with HTTP " + response.code(), response.code());
            }
            if (bytes.length == 0) {
                throw new FlipkartApiException("Report download was empty", 200);
            }
            return new DownloadedReport(bytes, response.header("Content-Type"),
                    filenameOf(response.header("Content-Disposition")));
        } catch (IOException e) {
            throw new FlipkartApiException("Could not download the report", e);
        }
    }

    /** POST when body != null, otherwise GET. */
    private byte[] call(String path, Object body) {
        String token = tokenProvider.getToken();
        if (token == null || token.isBlank()) {
            throw new FlipkartApiException("Flipkart credentials are not configured", 0);
        }
        try {
            Request.Builder builder = new Request.Builder().url(baseUrl + path).header("Authorization", "Bearer " + token);
            if (body == null) {
                builder.get();
            } else {
                builder.post(RequestBody.create(mapper.writeValueAsString(body), JSON));
            }
            try (Response response = client.newCall(builder.build()).execute()) {
                byte[] bytes = response.body() == null ? new byte[0] : response.body().bytes();
                if (!response.isSuccessful()) {
                    String text = new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
                    String hint = response.code() == 401 || response.code() == 403
                            ? " - the Reports API is a paid, partner-only service; ask api-partner-support@flipkart.com to enable it"
                            : "";
                    throw new FlipkartApiException("Flipkart " + (body == null ? "GET " : "POST ") + path + " failed with HTTP "
                            + response.code() + ": " + (text.length() > 300 ? text.substring(0, 300) + "..." : text) + hint,
                            response.code());
                }
                return bytes;
            }
        } catch (IOException e) {
            throw new FlipkartApiException("Could not reach Flipkart (" + path + ")", e);
        }
    }

    private JsonNode readJson(byte[] bytes) {
        try {
            return mapper.readTree(bytes);
        } catch (IOException e) {
            throw new FlipkartApiException("Flipkart returned a non-JSON response", e);
        }
    }

    static String filenameOf(String contentDisposition) {
        if (contentDisposition == null) {
            return null;
        }
        java.util.regex.Matcher m = java.util.regex.Pattern
                .compile("filename\\*?=(?:UTF-8'')?\"?([^\";]+)\"?", java.util.regex.Pattern.CASE_INSENSITIVE)
                .matcher(contentDisposition);
        return m.find() ? m.group(1).trim() : null;
    }
}
