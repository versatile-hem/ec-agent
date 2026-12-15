package com.ek.app.analytics.app.exception;

import java.time.LocalDateTime;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.multipart.MaxUploadSizeExceededException;

import lombok.extern.slf4j.Slf4j;

/**
 * Applies to the analytics controllers only. Unscoped, its catch-all Exception handler would answer every
 * error in the whole app with a 500, hiding deliberate 400/401/403/503 answers (for example Google sign-in)
 * that GlobalExceptionHandler already maps correctly.
 */
@RestControllerAdvice(basePackages = "com.ek.app.analytics")
@Slf4j
public class AnalyticsExceptionHandler {
    
    @ExceptionHandler(FileUploadException.class)
    public ResponseEntity<ErrorResponse> handleFileUploadException(FileUploadException ex) {
        log.error("File upload error: {}", ex.getMessage(), ex);
        ErrorResponse response = ErrorResponse.builder()
            .code("FILE_UPLOAD_ERROR")
            .message(ex.getMessage())
            .timestamp(LocalDateTime.now())
            .build();
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(response);
    }
    
    @ExceptionHandler(FileParseException.class)
    public ResponseEntity<ErrorResponse> handleFileParseException(FileParseException ex) {
        log.error("File parse error: {}", ex.getMessage(), ex);
        ErrorResponse response = ErrorResponse.builder()
            .code("FILE_PARSE_ERROR")
            .message(ex.getMessage())
            .timestamp(LocalDateTime.now())
            .build();
        return ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY).body(response);
    }
    
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ErrorResponse> handleMaxUploadSizeExceededException(MaxUploadSizeExceededException ex) {
        log.error("File size exceeded: {}", ex.getMessage(), ex);
        ErrorResponse response = ErrorResponse.builder()
            .code("FILE_TOO_LARGE")
            .message("File size exceeds maximum allowed size (50MB)")
            .timestamp(LocalDateTime.now())
            .build();
        return ResponseEntity.status(HttpStatus.PAYLOAD_TOO_LARGE).body(response);
    }
    
    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleException(Exception ex) {
        log.error("Unexpected error: {}", ex.getMessage(), ex);
        ErrorResponse response = ErrorResponse.builder()
            .code("INTERNAL_SERVER_ERROR")
            .message("An unexpected error occurred")
            .timestamp(LocalDateTime.now())
            .details(ex.getMessage())
            .build();
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR).body(response);
    }
}
