package com.ek.app.analytics.app.exception;

public class FileParseException extends RuntimeException {
    
    public FileParseException(String message) {
        super(message);
    }
    
    public FileParseException(String message, Throwable cause) {
        super(message, cause);
    }
}
