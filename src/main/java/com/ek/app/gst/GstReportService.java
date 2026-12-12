package com.ek.app.gst;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import org.springframework.stereotype.Service;

import com.ek.app.service.NotificationService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** Collects every channel's GST reports for a month and sends one email. */
@Service
@RequiredArgsConstructor
@Slf4j
public class GstReportService {

    private final List<ChannelGstReportProvider> providers;
    private final GstReportMailer mailer;
    private final NotificationService notificationService;

    private final AtomicBoolean running = new AtomicBoolean(false);

    public boolean isRunning() {
        return running.get();
    }

    /** Runs the whole flow for one month. Returns false if a run is already in progress. */
    public boolean run(YearMonth month) {
        if (!running.compareAndSet(false, true)) {
            log.warn("GST report run for {} skipped: another run is in progress", month);
            return false;
        }
        try {
            List<ChannelGstReport> results = new ArrayList<>();
            providers.stream()
                    .sorted(Comparator.comparingInt(ChannelGstReportProvider::order))
                    .forEach(p -> {
                        try {
                            results.add(p.fetch(month));
                        } catch (Exception e) {
                            log.error("GST provider {} crashed", p.channel(), e);
                            results.add(ChannelGstReport.failed(p.channel(), month, e.getMessage()));
                        }
                    });
            mailer.send(month, results);
            return true;
        } catch (Exception e) {
            log.error("GST report email for {} failed", month, e);
            notificationService.notifyAdmin("GST report email for " + month + " failed: " + e.getMessage());
            return true;
        } finally {
            running.set(false);
        }
    }
}
