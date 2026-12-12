package com.ek.app.service;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.time.Duration;

import org.junit.jupiter.api.Test;

class PrinterServiceTimeoutTest {

    @Test
    void returnsTheTasksResultWhenItFinishesInTime() {
        assertTrue(PrinterService.runWithTimeout(() -> true, Duration.ofSeconds(2)));
        assertFalse(PrinterService.runWithTimeout(() -> false, Duration.ofSeconds(2)));
    }

    @Test
    void aHungPrintJobIsGivenUpInsteadOfBlockingForever() {
        long start = System.nanoTime();
        boolean result = PrinterService.runWithTimeout(() -> {
            Thread.sleep(60_000); // a printer that never answers
            return true;
        }, Duration.ofMillis(200));

        assertFalse(result);
        assertTrue(Duration.ofNanos(System.nanoTime() - start).toSeconds() < 5);
    }

    @Test
    void anExceptionInThePrintJobIsAFailureNotACrash() {
        assertFalse(PrinterService.runWithTimeout(() -> {
            throw new IllegalStateException("driver error");
        }, Duration.ofSeconds(2)));
    }
}
