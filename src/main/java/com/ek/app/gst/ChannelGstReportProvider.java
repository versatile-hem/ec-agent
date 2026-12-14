package com.ek.app.gst;

import java.time.YearMonth;

/**
 * One implementation per sales channel. To add Meesho, Amazon or your website later,
 * create another Spring bean implementing this interface; the monthly job and the email
 * pick it up automatically.
 */
public interface ChannelGstReportProvider {

    /** Channel name shown in the email, e.g. "FLIPKART". */
    String channel();

    /** Order in the email (lower first). */
    default int order() {
        return 100;
    }

    /** Fetch this channel's GST reports for the given month. Should not throw. */
    ChannelGstReport fetch(YearMonth month);
}
