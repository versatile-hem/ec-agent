package com.ek.app.flipkart;

import java.io.IOException;

import lombok.Getter;

/** Raised when Flipkart answers with a non-2xx HTTP status. */
@Getter
public class FlipkartApiException extends IOException {

    private final int httpStatus;
    private final String responseBody;

    public FlipkartApiException(String operation, int httpStatus, String responseBody) {
        super(operation + " failed: HTTP " + httpStatus + " " + responseBody);
        this.httpStatus = httpStatus;
        this.responseBody = responseBody;
    }
}
