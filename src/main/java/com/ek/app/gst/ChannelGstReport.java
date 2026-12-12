package com.ek.app.gst;

import java.time.YearMonth;
import java.util.List;
import java.util.Map;

/**
 * What one sales channel contributes to the monthly GST email.
 *
 * @param channel     e.g. FLIPKART, MEESHO, AMAZON
 * @param month       the month the reports cover
 * @param status      OK, PARTIAL, FAILED or NOT_CONFIGURED
 * @param message     short human-readable note for the email (why something failed, etc.)
 * @param attachments files to attach
 * @param summary     optional key figures shown in the email body (label -> value)
 */
public record ChannelGstReport(
        String channel,
        YearMonth month,
        Status status,
        String message,
        List<Attachment> attachments,
        Map<String, String> summary) {

    public enum Status { OK, PARTIAL, FAILED, NOT_CONFIGURED }

    public record Attachment(String fileName, String contentType, byte[] bytes) {
    }

    public static ChannelGstReport failed(String channel, YearMonth month, String message) {
        return new ChannelGstReport(channel, month, Status.FAILED, message, List.of(), Map.of());
    }
}
