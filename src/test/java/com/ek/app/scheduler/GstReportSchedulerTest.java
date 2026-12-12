package com.ek.app.scheduler;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.ek.app.flipkart.report.domain.GstReportService;
import com.ek.app.flipkart.report.domain.GstReportService.GstReport;
import com.ek.app.service.NotificationService;

class GstReportSchedulerTest {

    private static final String TO = "mailtohemchand@gmail.com, gaorav.malhotra@gmail.com";
    private final GstReportService reports = mock(GstReportService.class);
    private final NotificationService mail = mock(NotificationService.class);
    private final GstReportScheduler scheduler =
            new GstReportScheduler(reports, mail, TO, "0 0 9 11 * *", "Asia/Kolkata", false);
    private final YearMonth lastMonth = YearMonth.now(ZoneId.of("Asia/Kolkata")).minusMonths(1);

    @Test
    void emailsLastMonthsReportToBothRecipients() {
        when(reports.generate(lastMonth)).thenReturn(new GstReport(lastMonth, "r.csv", new byte[] { 1 }));

        scheduler.run();

        verify(mail).sendWithAttachment(eq(List.of("mailtohemchand@gmail.com", "gaorav.malhotra@gmail.com")),
                anyString(), anyString(), eq("r.csv"), any());
    }

    @Test
    void doesNotSendTheSameMonthTwice() {
        when(reports.generate(lastMonth)).thenReturn(new GstReport(lastMonth, "r.csv", new byte[] { 1 }));

        scheduler.run();
        scheduler.run();

        verify(mail, times(1)).sendWithAttachment(any(), anyString(), anyString(), anyString(), any());
    }

    @Test
    void failureAlertsAdminAndSendsNothing() {
        when(reports.generate(lastMonth)).thenThrow(new RuntimeException("HTTP 403"));

        scheduler.run();

        verify(mail, never()).sendWithAttachment(any(), anyString(), anyString(), anyString(), any());
        verify(mail).notifyAdmin(org.mockito.ArgumentMatchers.contains("HTTP 403"));
    }

    @Test
    void badCronOrEmptyRecipientsFailAtStartup() {
        assertThrows(IllegalArgumentException.class,
                () -> new GstReportScheduler(reports, mail, TO, "not a cron", "Asia/Kolkata", false));
        assertThrows(IllegalArgumentException.class,
                () -> new GstReportScheduler(reports, mail, " , ", "0 0 9 11 * *", "Asia/Kolkata", false));
    }
}
