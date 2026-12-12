package com.ek.app.flipkart.report.domain;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Duration;
import java.time.LocalDate;
import java.time.YearMonth;

import org.junit.jupiter.api.Test;

import com.ek.app.flipkart.fulfillment.domain.FlipkartApiException;
import com.ek.app.flipkart.report.domain.FlipkartReportClient.DownloadedReport;
import com.ek.app.flipkart.report.domain.FlipkartReportClient.ReportDetail;

class GstReportServiceTest {

    private final FlipkartReportClient client = mock(FlipkartReportClient.class);
    private final GstReportService service = new GstReportService(client, Duration.ofMillis(1), Duration.ofSeconds(2));

    @Test
    void triggersForTheWholeMonthPollsThenDownloads() {
        byte[] data = "gstin,amount\n".getBytes();
        when(client.trigger("gst_returns_report", LocalDate.of(2026, 2, 1), LocalDate.of(2026, 2, 28))).thenReturn("R-1");
        when(client.detail("R-1"))
                .thenReturn(new ReportDetail("R-1", "TRIGGERED", null, null))
                .thenReturn(new ReportDetail("R-1", "PROCESSING", null, null))
                .thenReturn(new ReportDetail("R-1", "COMPLETED", "https://api.flipkart.net/storage/R-1?x=1", "2026-03-14"));
        when(client.download("https://api.flipkart.net/storage/R-1?x=1"))
                .thenReturn(new DownloadedReport(data, "text/csv", null));

        GstReportService.GstReport report = service.generate(YearMonth.of(2026, 2));

        assertEquals("flipkart-gst-report-2026-02.csv", report.fileName());
        assertArrayEquals(data, report.content());
    }

    @Test
    void failedReportThrowsAndNothingIsDownloaded() {
        when(client.trigger(any(), any(), any())).thenReturn("R-2");
        when(client.detail("R-2")).thenReturn(new ReportDetail("R-2", "FAILED", null, null));

        assertThrows(FlipkartApiException.class, () -> service.generate(YearMonth.of(2026, 2)));
        verify(client, never()).download(any());
    }

    @Test
    void timesOutWhenNeverCompleted() {
        GstReportService quick = new GstReportService(client, Duration.ofMillis(1), Duration.ofMillis(30));
        when(client.trigger(any(), any(), any())).thenReturn("R-3");
        when(client.detail("R-3")).thenReturn(new ReportDetail("R-3", "PROCESSING", null, null));

        FlipkartApiException e = assertThrows(FlipkartApiException.class, () -> quick.generate(YearMonth.of(2026, 2)));
        assertEquals(true, e.getMessage().contains("still PROCESSING"));
    }

    @Test
    void extensionComesFromFilenameThenContentTypeThenMagicBytes() {
        assertEquals(".xlsx", GstReportService.extensionOf(new DownloadedReport(new byte[] { 1 }, null, "gstr.XLSX")));
        assertEquals(".xlsx", GstReportService.extensionOf(
                new DownloadedReport(new byte[] { 1 }, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", null)));
        assertEquals(".zip", GstReportService.extensionOf(new DownloadedReport(new byte[] { 'P', 'K', 3, 4, 5 }, null, null)));
        assertEquals(".csv", GstReportService.extensionOf(new DownloadedReport("a,b".getBytes(), null, null)));
    }

    @Test
    void parsesContentDispositionFilename() {
        assertEquals("gstr.csv", OkHttpFlipkartReportClient.filenameOf("attachment; filename=\"gstr.csv\""));
        assertEquals(null, OkHttpFlipkartReportClient.filenameOf(null));
    }
}
