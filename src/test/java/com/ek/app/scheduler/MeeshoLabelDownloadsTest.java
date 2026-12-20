package com.ek.app.scheduler;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import com.ek.app.meesho.order.domain.MeeshoApiException;
import com.ek.app.meesho.order.domain.MeeshoOrderService;
import com.ek.app.meesho.order.dto.LabelRequest;

class MeeshoLabelDownloadsTest {

    @TempDir
    Path dir;

    private final MeeshoOrderService orders = mock(MeeshoOrderService.class);
    private Instant now = Instant.parse("2026-12-20T04:00:00Z");
    private final Clock clock = new Clock() {
        public ZoneOffset getZone() { return ZoneOffset.UTC; }
        public Clock withZone(java.time.ZoneId z) { return this; }
        public Instant instant() { return now; }
    };

    private MeeshoLabelDownloads downloads() {
        return new MeeshoLabelDownloads(orders, dir, clock);
    }

    private static LabelRequest req(String id, String status, String url, int ok) {
        return new LabelRequest(id, status, "msg " + status, 100, url, ok, 1, null);
    }

    private List<Path> pdfs() throws IOException {
        try (Stream<Path> s = Files.walk(dir)) {
            return s.filter(p -> p.toString().endsWith(".pdf")).toList();
        }
    }

    @Test
    void onlyRequestsThatAppearedAfterOurAskAreOurs() {
        when(orders.getLabelRequests()).thenReturn(List.of(req("old", "PROCESSED", "u", 1), req("new1", "PROCESSING", null, 0)));
        MeeshoLabelDownloads d = downloads();
        assertEquals(1, d.rememberNewSince(Set.of("old"), null));
    }

    @Test
    void theIdMeeshoAnswersWithIsRememberedEvenIfHistoryHasNotCaughtUp() {
        when(orders.getLabelRequests()).thenReturn(List.of());
        assertEquals(1, downloads().rememberNewSince(Set.of(), "from-answer"));
    }

    @Test
    void aFinishedRequestIsSavedOnceAsAPdfInADayFolderAndThenForgotten() throws Exception {
        when(orders.getLabelRequests()).thenReturn(List.of(req("3254945_l4zbc_abc", "PROCESSED", "https://x/a.pdf", 2)));
        when(orders.downloadLabelPdf("https://x/a.pdf")).thenReturn("%PDF-1.4 hello".getBytes(StandardCharsets.UTF_8));
        MeeshoLabelDownloads d = downloads();
        d.rememberNewSince(Set.of(), "3254945_l4zbc_abc");

        var first = d.collect();

        assertEquals(1, first.saved());
        assertTrue(first.problems().isEmpty());
        assertEquals(List.of(dir.resolve("2026-12-20").resolve("3254945_l4zbc_abc.pdf")), pdfs());
        assertEquals("%PDF-1.4 hello", Files.readString(pdfs().get(0)));
        assertEquals(0, d.collect().saved(), "not downloaded a second time");
        verify(orders).downloadLabelPdf(anyString());
    }

    @Test
    void aRequestStillProcessingIsKeptForTheNextRun() throws Exception {
        MeeshoLabelDownloads d = downloads();
        when(orders.getLabelRequests()).thenReturn(List.of(req("r1", "PROCESSING", null, 0)));
        d.rememberNewSince(Set.of(), "r1");
        assertEquals(0, d.collect().saved());
        assertTrue(pdfs().isEmpty());

        when(orders.getLabelRequests()).thenReturn(List.of(req("r1", "PROCESSED", "https://x/b.pdf", 1)));
        when(orders.downloadLabelPdf("https://x/b.pdf")).thenReturn("%PDF-1.7".getBytes(StandardCharsets.UTF_8));
        assertEquals(1, d.collect().saved());
    }

    @Test
    void aFailedRequestIsReportedAndDropped() {
        MeeshoLabelDownloads d = downloads();
        when(orders.getLabelRequests()).thenReturn(List.of(req("r1", "FAILED", null, 0)));
        d.rememberNewSince(Set.of(), "r1");
        var r = d.collect();
        assertEquals(1, r.problems().size());
        assertTrue(r.problems().get(0).contains("r1") && r.problems().get(0).contains("msg FAILED"));
        assertTrue(d.collect().problems().isEmpty(), "reported only once");
    }

    @Test
    void aFailedDownloadIsReportedAndRetriedOnTheNextRun() throws Exception {
        MeeshoLabelDownloads d = downloads();
        when(orders.getLabelRequests()).thenReturn(List.of(req("r1", "PROCESSED", "https://x/c.pdf", 1)));
        d.rememberNewSince(Set.of(), "r1");
        when(orders.downloadLabelPdf("https://x/c.pdf")).thenThrow(new MeeshoApiException("Label download failed: HTTP 503", 503));
        var bad = d.collect();
        assertEquals(0, bad.saved());
        assertTrue(bad.problems().get(0).contains("HTTP 503"));

        org.mockito.Mockito.doReturn("%PDF-1.4".getBytes(StandardCharsets.UTF_8)).when(orders).downloadLabelPdf("https://x/c.pdf");
        assertEquals(1, d.collect().saved());
    }

    @Test
    void whatWeAreWaitingForSurvivesARestart() {
        when(orders.getLabelRequests()).thenReturn(List.of(req("r1", "PROCESSED", "https://x/d.pdf", 1)));
        downloads().rememberNewSince(Set.of(), "r1");
        when(orders.downloadLabelPdf("https://x/d.pdf")).thenReturn("%PDF-1.4".getBytes(StandardCharsets.UTF_8));
        assertEquals(1, downloads().collect().saved(), "a new instance reads the saved list");
    }

    @Test
    void aRequestThatNeverFinishesIsGivenUpAfterTwoDays() {
        MeeshoLabelDownloads d = downloads();
        when(orders.getLabelRequests()).thenReturn(List.of(req("r1", "PROCESSING", null, 0)));
        d.rememberNewSince(Set.of(), "r1");
        now = now.plus(MeeshoLabelDownloads.GIVE_UP_AFTER).plus(Duration.ofMinutes(1));
        var r = d.collect();
        assertEquals(1, r.problems().size());
        assertTrue(r.problems().get(0).contains("48 hours"));
        assertTrue(d.collect().problems().isEmpty());
    }

    @Test
    void nothingIsAskedOfMeeshoWhenWeAreWaitingForNothing() {
        assertEquals(0, downloads().collect().saved());
        verify(orders, never()).getLabelRequests();
    }

    @Test
    void requestsFromTheHistoryThatWeDidNotMakeAreNeverDownloaded() throws Exception {
        MeeshoLabelDownloads d = downloads();
        when(orders.getLabelRequests()).thenReturn(List.of(req("old", "PROCESSED", "https://x/old.pdf", 5)));
        assertEquals(0, d.collect().saved());
        assertFalse(Files.exists(dir.resolve("2026-12-20")));
        verify(orders, never()).downloadLabelPdf(anyString());
    }

    // ---------------------------------------------------------------- printing

    private MeeshoLabelDownloads printing(List<byte[]> sink, boolean accepts) {
        return new MeeshoLabelDownloads(orders, dir, clock, pdf -> {
            sink.add(pdf);
            return accepts;
        });
    }

    private static PDRectangle cropOf(byte[] pdf) throws IOException {
        try (PDDocument doc = PDDocument.load(pdf)) {
            return doc.getPage(0).getCropBox();
        }
    }

    @Test
    void aFinishedRequestIsPrintedTrimmedToTheLabelWhileTheSavedFileKeepsTheOriginalPage() throws Exception {
        byte[] a4 = com.ek.app.service.PdfTrimTest.a4WithBlocks(new float[] { 40, 520, 280, 300 });
        when(orders.getLabelRequests()).thenReturn(List.of(req("r1", "PROCESSED", "https://x/e.pdf", 1)));
        when(orders.downloadLabelPdf("https://x/e.pdf")).thenReturn(a4);
        List<byte[]> sent = new java.util.ArrayList<>();
        MeeshoLabelDownloads d = printing(sent, true);
        d.rememberNewSince(Set.of(), "r1");

        var result = d.collect();

        assertEquals(1, result.saved());
        assertEquals(1, result.printed());
        assertEquals(1, sent.size());
        assertTrue(cropOf(sent.get(0)).getWidth() < 400, "the printer gets the label area, not the whole A4 sheet");
        assertEquals(595, cropOf(Files.readAllBytes(pdfs().get(0))).getWidth(), 1, "the saved copy is exactly what Meesho sent");
        assertEquals(0, d.collect().printed(), "forgotten after a successful print: never printed twice");
        assertEquals(1, sent.size());
    }

    @Test
    void aPrinterThatRefusesKeepsTheRequestAndTheNextRunPrintsIt() throws Exception {
        when(orders.getLabelRequests()).thenReturn(List.of(req("r1", "PROCESSED", "https://x/f.pdf", 1)));
        when(orders.downloadLabelPdf("https://x/f.pdf")).thenReturn("%PDF-1.4 x".getBytes(StandardCharsets.UTF_8));
        List<byte[]> sent = new java.util.ArrayList<>();
        MeeshoLabelDownloads offline = printing(sent, false);
        offline.rememberNewSince(Set.of(), "r1");

        var first = offline.collect();

        assertEquals(1, first.saved(), "the PDF is saved even when the printer is off");
        assertEquals(0, first.printed());
        assertTrue(first.problems().get(0).contains("printer did not accept") && first.problems().get(0).contains("r1"));
        assertEquals(1, pdfs().size());

        MeeshoLabelDownloads online = printing(sent, true);
        var second = online.collect();
        assertEquals(1, second.printed());
        assertEquals(0, second.saved(), "the file already existed, so it is not counted as new again");
        assertTrue(second.problems().isEmpty());
        assertEquals(2, sent.size());
    }

    @Test
    void aPageThatCannotBeReadIsPrintedAsItIs() {
        byte[] odd = "%PDF-1.4 not really a pdf".getBytes(StandardCharsets.UTF_8);
        when(orders.getLabelRequests()).thenReturn(List.of(req("r1", "PROCESSED", "https://x/g.pdf", 1)));
        when(orders.downloadLabelPdf("https://x/g.pdf")).thenReturn(odd);
        List<byte[]> sent = new java.util.ArrayList<>();
        MeeshoLabelDownloads d = printing(sent, true);
        d.rememberNewSince(Set.of(), "r1");
        assertEquals(1, d.collect().printed());
        assertEquals(List.of(odd), sent);
    }
}
