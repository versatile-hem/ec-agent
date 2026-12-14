package com.ek.app.flipkart.report;

import java.io.IOException;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.ek.app.flipkart.FlipkartApiException;
import com.ek.app.flipkart.FlipkartAuthService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;

/**
 * Flipkart Report Management API.
 * Docs: https://seller.flipkart.com/api-docs/reports-api-docs/RMAPIRef.html
 * Note: Flipkart says this API is paid and available only via partner / 3rd-party tokens.
 */
@Service
@RequiredArgsConstructor
@Slf4j
public class FlipkartReportClient {

    private static final MediaType JSON = MediaType.parse("application/json; charset=utf-8");

    private final FlipkartAuthService authService;
    private final ObjectMapper mapper;
    private final OkHttpClient client = new OkHttpClient();

    @Value("${flipkart.api.base}")
    private String baseUrl;

    public record DownloadedFile(String fileName, String contentType, byte[] bytes) {
    }

    /** POST /reports/{type} - returns the report_id. */
    public String trigger(String reportType, LocalDate from, LocalDate to) throws IOException {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("from_date", from.toString());
        params.put("to_date", to.toString());
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("correlation_id", UUID.randomUUID().toString());
        body.put("parameters", params);

        Request req = new Request.Builder()
                .url(baseUrl + "/reports/" + reportType)
                .header("Authorization", "Bearer " + authService.getToken())
                .post(RequestBody.create(mapper.writeValueAsString(body), JSON))
                .build();
        JsonNode json = executeJson(req, "Trigger report " + reportType);
        String reportId = json.path("report_id").asText(null);
        if (reportId == null || reportId.isBlank()) {
            throw new IOException("Flipkart returned no report_id for " + reportType + ": " + json);
        }
        log.info("Triggered Flipkart report {} ({} to {}): {}", reportType, from, to, reportId);
        return reportId;
    }

    /** GET /reports/{id}/detail - status TRIGGERED, PROCESSING, COMPLETED, EXPIRED or FAILED. */
    public JsonNode detail(String reportId) throws IOException {
        Request req = new Request.Builder()
                .url(baseUrl + "/reports/" + reportId + "/detail")
                .header("Authorization", "Bearer " + authService.getToken())
                .get()
                .build();
        return executeJson(req, "Report detail " + reportId);
    }

    /**
     * Downloads the finished report. The location is usually a pre-signed URL that must be
     * fetched WITHOUT our bearer token; if that is refused we retry with the token.
     */
    public DownloadedFile download(String location, String baseName) throws IOException {
        String url = location.startsWith("/") ? baseUrl + location : location;
        try {
            return fetch(new Request.Builder().url(url).get().build(), baseName);
        } catch (FlipkartApiException e) {
            if (e.getHttpStatus() != 401 && e.getHttpStatus() != 403) throw e;
            Request withAuth = new Request.Builder().url(url)
                    .header("Authorization", "Bearer " + authService.getToken()).get().build();
            return fetch(withAuth, baseName);
        }
    }

    // ------------------------------------------------------------------

    private DownloadedFile fetch(Request req, String baseName) throws IOException {
        try (Response resp = client.newCall(req).execute()) {
            if (!resp.isSuccessful()) {
                String body = resp.body() == null ? "" : resp.body().string();
                throw new FlipkartApiException("Report download", resp.code(), body);
            }
            byte[] bytes = resp.body() == null ? new byte[0] : resp.body().bytes();
            String contentType = resp.header("Content-Type", "application/octet-stream");
            String disposition = resp.header("Content-Disposition", "");
            return new DownloadedFile(baseName + extension(req.url().encodedPath(), contentType, disposition, bytes),
                    contentType, bytes);
        }
    }

    private JsonNode executeJson(Request req, String operation) throws IOException {
        try (Response resp = client.newCall(req).execute()) {
            String body = resp.body() == null ? "" : resp.body().string();
            if (!resp.isSuccessful()) {
                throw new FlipkartApiException(operation, resp.code(), body);
            }
            return body.isBlank() ? mapper.createObjectNode() : mapper.readTree(body);
        }
    }

    /** Best guess at the file type so the email attachment opens correctly. */
    static String extension(String path, String contentType, String disposition, byte[] bytes) {
        String lower = (disposition + " " + path).toLowerCase();
        for (String ext : new String[] { ".xlsx", ".xls", ".csv", ".zip", ".pdf" }) {
            if (lower.contains(ext)) return ext;
        }
        String ct = contentType == null ? "" : contentType.toLowerCase();
        if (ct.contains("spreadsheetml")) return ".xlsx";
        if (ct.contains("ms-excel")) return ".xls";
        if (ct.contains("csv")) return ".csv";
        if (ct.contains("zip")) return ".zip";
        if (ct.contains("pdf")) return ".pdf";
        // .xlsx files are zip archives too; "PK" magic bytes -> call it .zip so nothing is lost
        if (bytes.length > 1 && bytes[0] == 'P' && bytes[1] == 'K') return ".zip";
        return ".bin";
    }
}
