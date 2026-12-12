package com.ek.app.gst;

import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;
import org.springframework.web.util.HtmlUtils;

import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** Builds and sends one generic GST email covering every channel. */
@Component
@RequiredArgsConstructor
@Slf4j
public class GstReportMailer {

    private static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);

    private final JavaMailSender mailSender;

    @Value("${gst.report.recipients:${alert.recipients}}")
    private String recipients;

    @Value("${gst.report.cc:}")
    private String cc;

    @Value("${gst.report.from:${spring.mail.username:}}")
    private String from;

    @Value("${gst.report.company-name:Earendel Online Service Pvt Ltd}")
    private String companyName;

    public void send(YearMonth month, List<ChannelGstReport> reports) throws Exception {
        MimeMessage msg = mailSender.createMimeMessage();
        MimeMessageHelper h = new MimeMessageHelper(msg, true, "UTF-8");
        h.setTo(split(recipients));
        if (cc != null && !cc.isBlank()) h.setCc(split(cc));
        if (from != null && !from.isBlank()) h.setFrom(from);

        long missing = reports.stream().filter(r -> r.status() != ChannelGstReport.Status.OK).count();
        String subject = "GST reports - " + month.format(MONTH) + " - " + companyName
                + (missing > 0 ? " (action needed: " + missing + " channel(s) incomplete)" : "");
        h.setSubject(subject);
        h.setText(plainText(month, reports), html(month, reports));

        for (ChannelGstReport r : reports) {
            for (ChannelGstReport.Attachment a : r.attachments()) {
                h.addAttachment(a.fileName(), new ByteArrayResource(a.bytes()), a.contentType());
            }
        }
        mailSender.send(msg);
        log.info("GST email for {} sent to {}", month, recipients);
    }

    private String html(YearMonth month, List<ChannelGstReport> reports) {
        StringBuilder b = new StringBuilder();
        b.append("<div style='font-family:Arial,sans-serif;font-size:14px'>")
         .append("<p>Hello,</p><p>Please find attached the marketplace GST reports of <b>")
         .append(esc(companyName)).append("</b> for <b>").append(month.format(MONTH)).append("</b>.</p>")
         .append("<table cellpadding='6' cellspacing='0' border='1' style='border-collapse:collapse'>")
         .append("<tr style='background:#f2f2f2'><th align='left'>Channel</th><th align='left'>Status</th>")
         .append("<th align='left'>Details</th></tr>");
        for (ChannelGstReport r : reports) {
            b.append("<tr><td>").append(esc(r.channel())).append("</td><td>").append(statusText(r.status()))
             .append("</td><td>");
            for (Map.Entry<String, String> e : r.summary().entrySet()) {
                b.append(esc(e.getKey())).append(": ").append(esc(e.getValue())).append("<br>");
            }
            if (r.status() != ChannelGstReport.Status.OK && r.message() != null) {
                b.append("<i>").append(esc(r.message())).append("</i>");
            }
            b.append("</td></tr>");
        }
        b.append("</table><p>Generated automatically by ec-agent. Reply to this email if anything looks wrong.</p></div>");
        return b.toString();
    }

    private String plainText(YearMonth month, List<ChannelGstReport> reports) {
        StringBuilder b = new StringBuilder("GST reports for " + month.format(MONTH) + " - " + companyName + "\n\n");
        for (ChannelGstReport r : reports) {
            b.append(r.channel()).append(": ").append(statusText(r.status())).append('\n');
            r.summary().forEach((k, v) -> b.append("  ").append(k).append(": ").append(v).append('\n'));
            if (r.status() != ChannelGstReport.Status.OK && r.message() != null) {
                b.append("  Note: ").append(r.message()).append('\n');
            }
        }
        return b.toString();
    }

    private static String statusText(ChannelGstReport.Status s) {
        return switch (s) {
            case OK -> "Attached";
            case PARTIAL -> "Partly attached";
            case FAILED -> "Not available";
            case NOT_CONFIGURED -> "Not set up yet";
        };
    }

    private static String esc(String s) {
        return s == null ? "" : HtmlUtils.htmlEscape(s);
    }

    private static String[] split(String list) {
        return java.util.Arrays.stream(list.split(",")).map(String::trim).filter(s -> !s.isEmpty()).toArray(String[]::new);
    }
}
