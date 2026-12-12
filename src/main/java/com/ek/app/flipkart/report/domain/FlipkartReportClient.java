package com.ek.app.flipkart.report.domain;

import java.time.LocalDate;

/** Flipkart Report Management API: trigger a report, poll its status, download the file. */
public interface FlipkartReportClient {

    /** @return the report_id of the newly triggered report */
    String trigger(String reportType, LocalDate from, LocalDate to);

    ReportDetail detail(String reportId);

    DownloadedReport download(String location);

    /** @param status TRIGGERED, PROCESSING, COMPLETED, EXPIRED or FAILED; location is set only when COMPLETED */
    record ReportDetail(String reportId, String status, String location, String expiry) {
    }

    /** @param filename from Content-Disposition, may be null */
    record DownloadedReport(byte[] content, String contentType, String filename) {
    }
}
