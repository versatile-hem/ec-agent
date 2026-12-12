package com.ek.app.gst.flipkart;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import com.ek.app.flipkart.FlipkartApiException;
import com.ek.app.flipkart.report.FlipkartReportClient;
import com.ek.app.flipkart.report.FlipkartReportClient.DownloadedFile;
import com.ek.app.gst.ChannelGstReport;
import com.ek.app.gst.ChannelGstReport.Attachment;
import com.ek.app.gst.ChannelGstReport.Status;
import com.ek.app.gst.ChannelGstReportProvider;
import com.fasterxml.jackson.databind.JsonNode;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Flipkart: requests the GSTR report (and, by default, the sales ledger) for the month,
 * waits for Flipkart to build them, downloads them and hands them to the GST email.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class FlipkartGstReportProvider implements ChannelGstReportProvider {

    private final FlipkartReportClient reportClient;

    @Value("${gst.flipkart.enabled:true}")
    private boolean enabled;

    /** Comma-separated Flipkart report types to include. */
    @Value("${gst.flipkart.report-types:gst_returns_report,sales_ledger}")
    private List<String> reportTypes;

    @Value("${gst.flipkart.poll-interval-seconds:60}")
    private long pollIntervalSeconds;

    @Value("${gst.flipkart.max-wait-minutes:60}")
    private long maxWaitMinutes;

    @Override
    public String channel() {
        return "FLIPKART";
    }

    @Override
    public int order() {
        return 10;
    }

    @Override
    public ChannelGstReport fetch(YearMonth month) {
        if (!enabled) {
            return new ChannelGstReport(channel(), month, Status.NOT_CONFIGURED,
                    "Flipkart GST reports are switched off (gst.flipkart.enabled=false)", List.of(), Map.of());
        }
        LocalDate from = month.atDay(1);
        LocalDate to = month.atEndOfMonth();

        List<Attachment> attachments = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        Map<String, String> summary = new LinkedHashMap<>();
        summary.put("Period", from + " to " + to);

        for (String rawType : reportTypes) {
            String type = rawType.trim();
            if (type.isEmpty()) continue;
            try {
                DownloadedFile file = fetchOne(type, from, to, month);
                attachments.add(new Attachment(file.fileName(), file.contentType(), file.bytes()));
                summary.put(label(type), "attached (" + file.fileName() + ")");
            } catch (FlipkartApiException e) {
                String why = (e.getHttpStatus() == 401 || e.getHttpStatus() == 403)
                        ? "not allowed for this API app (Flipkart Reports API is partner-only and paid; ask api-partner-support@flipkart.com)"
                        : "HTTP " + e.getHttpStatus() + " " + shorten(e.getResponseBody());
                problems.add(label(type) + ": " + why);
                summary.put(label(type), "missing");
                log.warn("Flipkart {} for {} failed: {}", type, month, e.getMessage());
            } catch (Exception e) {
                problems.add(label(type) + ": " + e.getMessage());
                summary.put(label(type), "missing");
                log.warn("Flipkart {} for {} failed", type, month, e);
            }
        }

        Status status = attachments.isEmpty() ? Status.FAILED
                : problems.isEmpty() ? Status.OK : Status.PARTIAL;
        String message = problems.isEmpty() ? "All Flipkart reports attached." : String.join("; ", problems);
        return new ChannelGstReport(channel(), month, status, message, attachments, summary);
    }

    private DownloadedFile fetchOne(String type, LocalDate from, LocalDate to, YearMonth month) throws Exception {
        String reportId = reportClient.trigger(type, from, to);
        Instant deadline = Instant.now().plus(Duration.ofMinutes(maxWaitMinutes));
        while (Instant.now().isBefore(deadline)) {
            Thread.sleep(Duration.ofSeconds(pollIntervalSeconds).toMillis());
            JsonNode detail = reportClient.detail(reportId);
            String status = detail.path("status").asText("");
            log.info("Flipkart report {} ({}) status {}", reportId, type, status);
            switch (status) {
                case "COMPLETED" -> {
                    String location = detail.path("location").asText(null);
                    if (location == null || location.isBlank()) {
                        throw new IllegalStateException("COMPLETED but no download location");
                    }
                    return reportClient.download(location, "flipkart-" + type + "-" + month);
                }
                case "FAILED", "EXPIRED" -> throw new IllegalStateException("Flipkart marked the report " + status);
                default -> { /* TRIGGERED / PROCESSING: keep waiting */ }
            }
        }
        throw new IllegalStateException("not ready after " + maxWaitMinutes + " minutes (report_id " + reportId + ")");
    }

    private static String label(String type) {
        return switch (type) {
            case "gst_returns_report" -> "GSTR report (GSTR-1 / GSTR-8 summary)";
            case "sales_ledger" -> "Sales report";
            case "settled_transaction_ledger" -> "Settled transactions";
            default -> type;
        };
    }

    private static String shorten(String s) {
        if (s == null) return "";
        return s.length() > 200 ? s.substring(0, 200) + "..." : s;
    }
}
