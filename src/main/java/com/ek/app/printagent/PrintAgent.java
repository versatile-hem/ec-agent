package com.ek.app.printagent;

import java.util.List;
import java.util.function.Consumer;

/**
 * One round of the print app: sign in if needed, read the settings, ask for labels, print each one and report the result.
 * Kept free of timers and files so it can be tested; {@link PrintAgentMain} adds the loop.
 */
public class PrintAgent {

    /** Prints one label PDF. Return false (or throw) when it could not be handed to the printer. */
    public interface Printer {
        boolean print(byte[] pdf, AgentApi.Config config, AgentApi.Label label);

        List<String> installed();
    }

    private final AgentApi api;
    private final Printer printer;
    private final String hostname;
    private final String version;
    private final Consumer<String> log;
    private boolean signedIn;
    private long lastConfigVersion = -1;
    private AgentApi.Config config;

    public PrintAgent(AgentApi api, Printer printer, String hostname, String version, Consumer<String> log) {
        this.api = api;
        this.printer = printer;
        this.hostname = hostname;
        this.version = version;
        this.log = log;
    }

    /** @return how many labels were printed in this round; {@code 0} when there was nothing to do */
    public int runOnce() {
        try {
            return round();
        } catch (AgentApi.Unauthorized e) {
            if (!signedIn) throw e; // wrong id/secret: do not loop
            signedIn = false; // token ran out: sign in again once and retry
            return round();
        }
    }

    private int round() {
        if (!signedIn) {
            api.signIn();
            signedIn = true;
            log.accept("Signed in to Tamqor");
        }
        AgentApi.Config c = api.config();
        if (c.configVersion() != lastConfigVersion) {
            log.accept("Settings updated: printer=" + (c.printerName() == null ? "(default)" : c.printerName()) + ", label " + c.labelWidthMm() + "x" + c.labelHeightMm() + " mm, "
                    + c.batchSize() + " at a time, " + c.gapSeconds() + "s gap");
            lastConfigVersion = c.configVersion();
        }
        config = c;
        if (c.paused()) {
            return 0;
        }
        List<AgentApi.Label> labels = api.poll(hostname, version, printer.installed());
        int printed = 0;
        for (AgentApi.Label l : labels) {
            boolean ok;
            String error = null;
            try {
                ok = printer.print(l.pdf(), c, l);
                if (!ok) error = "the printer did not accept the label";
            } catch (RuntimeException e) {
                ok = false;
                error = e.getMessage();
            }
            api.result(l.id(), ok, error);
            if (ok) {
                printed++;
                log.accept("Printed " + ("TEST".equals(l.kind()) ? "test label" : "label for shipment " + l.shipmentId()));
            } else {
                log.accept("Could not print " + (l.shipmentId() == null ? "label " + l.id() : l.shipmentId()) + ": " + error);
            }
            if (c.gapSeconds() > 0) sleep(Math.min(c.gapSeconds(), 10) * 1000L);
        }
        return printed;
    }

    /** Seconds to wait before the next round. */
    public int pollSeconds() {
        return config == null ? 15 : Math.max(5, Math.min(config.pollSeconds(), 120));
    }

    protected void sleep(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
