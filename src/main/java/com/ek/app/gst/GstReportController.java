package com.ek.app.gst;

import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import lombok.RequiredArgsConstructor;

/**
 * Manual run, e.g. to (re)send November:
 *   POST /api/reports/gst/run?month=2026-11     (ADMIN only, via the existing /api/** rule)
 * Runs in the background because Flipkart can take a while to build the report.
 */
@RestController
@RequestMapping("/api/reports/gst")
@RequiredArgsConstructor
public class GstReportController {

    private final GstReportService gstReportService;

    @PostMapping("/run")
    public ResponseEntity<Map<String, Object>> run(@RequestParam String month) {
        YearMonth ym;
        try {
            ym = YearMonth.parse(month);
        } catch (DateTimeParseException e) {
            return ResponseEntity.badRequest().body(Map.of("error", "month must look like 2026-11"));
        }
        if (gstReportService.isRunning()) {
            return ResponseEntity.status(409).body(Map.of("error", "A GST report run is already in progress"));
        }
        CompletableFuture.runAsync(() -> gstReportService.run(ym));
        return ResponseEntity.accepted().body(Map.of(
                "month", ym.toString(),
                "status", "started",
                "note", "The email is sent when all channels finish (Flipkart can take up to gst.flipkart.max-wait-minutes)."));
    }
}
