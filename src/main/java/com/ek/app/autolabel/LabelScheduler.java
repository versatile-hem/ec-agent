package com.ek.app.autolabel;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import com.ek.app.account.AccountRepository;
import com.ek.app.account.SubscriptionService;
import com.ek.app.service.NotificationService;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Every minute, runs the sellers whose turn it is (each has their own interval). One seller's failure never stops the
 * others. A seller whose trial or plan has ended is skipped, so no work is done for them.
 */
@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(name = "autolabel.scheduler.enabled", havingValue = "true", matchIfMissing = true)
public class LabelScheduler {

    private final LabelSettingsRepo settingsRepo;
    private final LabelJobRepo jobs;
    private final LabelEngine engine;
    private final AccountRepository accounts;
    private final SubscriptionService subscriptions;
    private final NotificationService mail;

    @Scheduled(fixedDelayString = "${autolabel.scheduler.delay-ms:60000}", initialDelayString = "${autolabel.scheduler.initial-delay-ms:30000}")
    public void tick() {
        Instant now = Instant.now();
        for (LabelSettings s : settingsRepo.findByEnabledTrue()) {
            try {
                if (s.getNextRunAt() != null && s.getNextRunAt().isAfter(now)) continue;
                if (!entitled(s.getAccountId())) continue;
                engine.cycle(s.getAccountId(), false);
            } catch (RuntimeException e) {
                log.error("Auto-label run for account {} failed: {}", s.getAccountId(), e.getMessage());
            }
        }
        sendSummaries();
    }

    /** Nightly: label PDFs of shipments finished more than a week ago are cleared, so the database does not grow for ever. */
    @Scheduled(cron = "${autolabel.cleanup-cron:0 30 3 * * *}", zone = "Asia/Kolkata")
    public void cleanup() {
        int n = jobs.clearOldLabels(Instant.now().minus(java.time.Duration.ofDays(RETAIN_DAYS)));
        if (n > 0) log.info("Cleared {} old label PDF(s)", n);
    }

    static final int RETAIN_DAYS = 7;

    private boolean entitled(Long accountId) {
        return accounts.findById(accountId).map(a -> subscriptions.view(a).entitled()).orElse(false);
    }

    /** About 8 PM India time, once a day, for sellers who asked for the summary. */
    private void sendSummaries() {
        LocalTime t = LocalTime.now(LabelEngine.IST);
        if (t.isBefore(LocalTime.of(20, 0)) || t.isAfter(LocalTime.of(21, 30))) return;
        String today = LocalDate.now(LabelEngine.IST).toString();
        Instant since = LocalDate.now(LabelEngine.IST).atStartOfDay(LabelEngine.IST).toInstant();
        for (LabelSettings s : settingsRepo.findByEnabledTrue()) {
            try {
                if (!s.isDailySummary() || s.getAlertEmail() == null || today.equals(s.getLastSummaryOn())) continue;
                long printed = jobs.countPrintedSince(s.getAccountId(), since);
                long waiting = jobs.findByAccountIdAndStatusIn(s.getAccountId(), java.util.List.of(LabelJob.NEEDS_INFO, LabelJob.HELD, LabelJob.FAILED)).size();
                boolean sent = mail.sendTo(s.getAlertEmail(), "Tamqor: today's labels",
                        "Labels printed today: " + printed + "\nOrders that need you: " + waiting + "\n\nOpen Operations > Dispatch & labels in Tamqor to see them.");
                if (sent) {
                    s.setLastSummaryOn(today);
                    settingsRepo.save(s);
                }
            } catch (RuntimeException e) {
                log.warn("Daily summary for account {} failed: {}", s.getAccountId(), e.getMessage());
            }
        }
    }
}
