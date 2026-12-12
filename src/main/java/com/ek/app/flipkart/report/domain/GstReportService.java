package com.ek.app.flipkart.report.domain;

import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.Locale;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import com.ek.app.flipkart.fulfillment.domain.FlipkartApiException;
import com.ek.app.flipkart.report.domain.FlipkartReportClient.DownloadedReport;
import com.ek.app.flipkart.report.domain.FlipkartReportClient.ReportDetail;

import lombok.extern.slf4j.Slf4j;

/** Generates the Flipkart GSTR report (gst_returns_report) for a month: trigger, poll until COMPLETED, download. */
@Service
@Slf4j
public class GstReportService {

    public static final String REPORT_TYPE = "gst_returns_report";

    private final FlipkartReportClient client;
    private final Duration pollInterval;
    private final Duration timeout;

    @Autowired
    public GstReportService(FlipkartReportClient client,
            @Value("${gst.report.poll-seconds:15}") long pollSeconds,
            @Value("${gst.report.timeout-minutes:15}") long timeoutMinutes) {
        this(client, Duration.ofSeconds(pollSeconds), Duration.ofMinutes(timeoutMinutes));
    }

    GstReportService(FlipkartReportClient client, Duration pollInterval, Duration timeout) {
        this.client = client;
        this.pollInterval = pollInterval;
        this.timeout = timeout;
    }

    /** @param fileName e.g. flipkart-gst-report-2026-11.csv */
    public record GstReport(YearMonth month, String fileName, byte[] content) {
    }

    public GstReport generate(YearMonth month) {
        LocalDate from = month.atDay(1);
        LocalDate to = month.atEndOfMonth();
        String reportId = client.trigger(REPORT_TYPE, from, to);
        log.info("GST report {} triggered for {} to {} (report_id {})", REPORT_TYPE, from, to, reportId);

        long deadline = System.nanoTime() + timeout.toNanos();
        while (true) {
            ReportDetail detail = client.detail(reportId);
            String status = detail.status() == null ? "" : detail.status().toUpperCase(Locale.ROOT);
            if ("COMPLETED".equals(status)) {
                if (detail.location() == null || detail.location().isBlank()) {
                    throw new FlipkartApiException("Report " + reportId + " is COMPLETED but has no download location", 200);
                }
                DownloadedReport file = client.download(detail.location());
                String name = "flipkart-gst-report-" + month + extensionOf(file);
                log.info("GST report {} downloaded: {} ({} bytes)", reportId, name, file.content().length);
                return new GstReport(month, name, file.content());
            }
            if ("FAILED".equals(status) || "EXPIRED".equals(status)) {
                throw new FlipkartApiException("Flipkart report " + reportId + " ended as " + status, 200);
            }
            if (System.nanoTime() >= deadline) {
                throw new FlipkartApiException("Flipkart report " + reportId + " was still " + status + " after "
                        + timeout.toMinutes() + " minutes", 200);
            }
            sleep();
        }
    }

    private void sleep() {
        try {
            Thread.sleep(pollInterval.toMillis());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new FlipkartApiException("Interrupted while waiting for the GST report", e);
        }
    }

    /** Extension from the server's filename, else the content type, else the file's magic bytes, else .csv. */
    static String extensionOf(DownloadedReport file) {
        String name = file.filename();
        if (name != null && name.lastIndexOf('.') > 0 && name.length() - name.lastIndexOf('.') <= 6) {
            return name.substring(name.lastIndexOf('.')).toLowerCase(Locale.ROOT);
        }
        String type = file.contentType() == null ? "" : file.contentType().toLowerCase(Locale.ROOT);
        if (type.contains("spreadsheetml")) {
            return ".xlsx";
        }
        if (type.contains("ms-excel")) {
            return ".xls";
        }
        if (type.contains("zip")) {
            return ".zip";
        }
        if (type.contains("pdf")) {
            return ".pdf";
        }
        if (type.contains("csv")) {
            return ".csv";
        }
        byte[] b = file.content();
        if (b.length > 4 && b[0] == 'P' && b[1] == 'K') {
            return ".zip";
        }
        if (b.length > 4 && b[0] == '%' && b[1] == 'P' && b[2] == 'D' && b[3] == 'F') {
            return ".pdf";
        }
        return ".csv";
    }
}
