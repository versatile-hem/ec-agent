package com.ek.app.flipkart.fulfillment.domain;

/** A Flipkart call failed at transport level or returned a non-2xx status. */
public class FlipkartApiException extends RuntimeException {

    private final int httpStatus;

    public FlipkartApiException(String message, int httpStatus) {
        super(message);
        this.httpStatus = httpStatus;
    }

    public FlipkartApiException(String message, Throwable cause) {
        super(message, cause);
        this.httpStatus = -1;
    }

    public int getHttpStatus() {
        return httpStatus;
    }
}
