package com.ek.app.gst;

import java.time.YearMonth;
import java.time.ZoneId;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Every month (default: 11th at 09:00 IST) emails the previous month's GST reports.
 * Change with gst.report.cron; use "-" to switch the schedule off.
 */
@Component
@RequiredArgsConstructor
@Slf4j
public class GstReportScheduler {

    private final GstReportService gstReportService;

    @Value("${gst.report.zone:Asia/Kolkata}")
    private String zone;

    @Scheduled(cron = "${gst.report.cron:0 0 9 11 * *}", zone = "${gst.report.zone:Asia/Kolkata}")
    public void monthly() {
        YearMonth lastMonth = YearMonth.now(ZoneId.of(zone)).minusMonths(1);
        log.info("Monthly GST report run for {}", lastMonth);
        gstReportService.run(lastMonth);
    }
}
