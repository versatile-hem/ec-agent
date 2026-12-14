package com.ek.app.meesho.order.domain;

public class MeeshoApiException extends RuntimeException {

    private final int httpStatus;

    public MeeshoApiException(String message, int httpStatus) {
        super(message);
        this.httpStatus = httpStatus;
    }

    public int getHttpStatus() {
        return httpStatus;
    }
}
