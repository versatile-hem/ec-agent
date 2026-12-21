package com.ek.app.printagent;

import java.util.List;

/** The print app's view of the Tamqor server. */
public interface AgentApi {

    /** Thrown when the server says the sign-in is no longer valid (token expired, or the app was removed). */
    class Unauthorized extends RuntimeException {
        public Unauthorized(String message) {
            super(message);
        }
    }

    record Config(long configVersion, int pollSeconds, int gapSeconds, int batchSize, String printerName, int labelWidthMm, int labelHeightMm, boolean paused) {
    }

    record Label(long id, String shipmentId, String kind, String sku, byte[] pdf) {
    }

    /** Signs in with the client id and secret. */
    void signIn();

    Config config();

    List<Label> poll(String hostname, String version, List<String> printers);

    void result(long labelId, boolean ok, String error);
}
