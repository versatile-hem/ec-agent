package com.ek.app.scheduler;

import java.time.Duration;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.CronTask;
import org.springframework.scheduling.config.FixedDelayTask;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.scheduling.support.CronTrigger;
import org.springframework.stereotype.Component;

import com.ek.app.flipkart.report.domain.GstReportService;
import com.ek.app.flipkart.report.domain.GstReportService.GstReport;
import com.ek.app.service.NotificationService;

import lombok.extern.slf4j.Slf4j;

/**
 * Emails last month's Flipkart GST report on the 11th of every month (default 09:00 Asia/Kolkata,
 * {@code gst.report.cron}). Active only when {@code gst.report.enabled=true}. With
 * {@code gst.report.run-now=true} it also runs once shortly after start-up, to test the whole path.
 * A failure emails the admin ({@code alert.recipients}).
 */
@Component
@ConditionalOnProperty(name = "gst.report.enabled", havingValue = "true")
@Slf4j
public class GstReportScheduler implements SchedulingConfigurer {

    private final GstReportService reports;
    private final NotificationService notifications;
    private final List<String> recipients;
    private final String cron;
    private final ZoneId zone;
    private final boolean runNow;
    private YearMonth lastSent;

    @Autowired
    public GstReportScheduler(GstReportService reports, NotificationService notifications,
            @Value("${gst.report.recipients}") String recipients,
            @Value("${gst.report.cron:0 0 9 11 * *}") String cron,
            @Value("${gst.report.zone:Asia/Kolkata}") String zone,
            @Value("${gst.report.run-now:false}") boolean runNow) {
        this.reports = reports;
        this.notifications = notifications;
        this.recipients = Arrays.stream(recipients.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toList();
        this.cron = cron;
        this.zone = ZoneId.of(zone);
        this.runNow = runNow;
        if (this.recipients.isEmpty()) {
            throw new IllegalArgumentException("gst.report.recipients must not be empty");
        }
        CronExpression.parse(cron); // fail at start-up on a bad cron
    }

    @Override
    public void configureTasks(ScheduledTaskRegistrar registrar) {
        registrar.addCronTask(new CronTask(this::run, new CronTrigger(cron, zone)));
        if (runNow) {
            registrar.addFixedDelayTask(new FixedDelayTask(this::runOnce, Duration.ofDays(3650), Duration.ofSeconds(20)));
        }
        log.info("GST report ENABLED: emails last month's Flipkart GST report to {} on cron '{}' ({}). Next run {}",
                recipients, cron, zone, nextRun());
    }

    private void runOnce() {
        run();
    }

    void run() {
        YearMonth month = YearMonth.now(zone).minusMonths(1);
        try {
            if (month.equals(lastSent)) {
                log.info("GST report for {} was already sent; skipping", month);
                return;
            }
            GstReport report = reports.generate(month);
            notifications.sendWithAttachment(recipients,
                    "Flipkart GST report - " + month,
                    "Hello,\n\nAttached is the Flipkart GST report (GSTR) for " + month
                            + ".\n\nSent automatically by the Flipkart agent.",
                    report.fileName(), report.content());
            lastSent = month;
            log.info("GST report for {} emailed to {}", month, recipients);
        } catch (Exception e) {
            log.error("GST report for {} failed: {}", month, e.getMessage());
            notifications.notifyAdmin("Monthly Flipkart GST report for " + month + " FAILED: " + e.getMessage()
                    + "\nIt was not emailed. Fix the problem and restart the agent with --gst.report.run-now=true to resend.");
        } finally {
            log.info("Next GST report run at {}", nextRun());
        }
    }

    private ZonedDateTime nextRun() {
        ZonedDateTime next = CronExpression.parse(cron).next(ZonedDateTime.now(zone));
        return next == null ? null : next.truncatedTo(ChronoUnit.SECONDS);
    }
}
