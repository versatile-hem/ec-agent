package com.ek.app.meesho.order.dto;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;

/**
 * One entry of Meesho's label download history: a label request and how far Meesho got with it. When it is
 * {@code PROCESSED}, {@code labelUrl} is a signed link to one merged PDF with all the labels of that request.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public record LabelRequest(
        @JsonProperty("request_id") String requestId,
        @JsonProperty("status") String status,
        @JsonProperty("status_message") String statusMessage,
        @JsonProperty("progress_percent") Integer progressPercent,
        @JsonProperty("label_url") String labelUrl,
        @JsonProperty("success_suborder_count") Integer successCount,
        @JsonProperty("total_suborder_count") Integer totalCount,
        @JsonProperty("requested_at_msg") String requestedAt) {

    /**
     * Finished, with a PDF to download. Meesho says {@code PROCESSED} when it is done and {@code DOWNLOADED} once someone
     * has opened it in the panel; the link works in both cases.
     */
    @JsonIgnore
    public boolean isReady() {
        return ("PROCESSED".equalsIgnoreCase(status) || "DOWNLOADED".equalsIgnoreCase(status))
                && labelUrl != null && !labelUrl.isBlank()
                && (successCount == null || successCount > 0);
    }

    /** Meesho gave up on it. */
    @JsonIgnore
    public boolean isFailed() {
        return "FAILED".equalsIgnoreCase(status) || "ERROR".equalsIgnoreCase(status);
    }
}
