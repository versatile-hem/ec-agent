package com.ek.app.pnl.parse;

import java.math.BigDecimal;

/**
 * One channel SKU (or Meesho catalog) for one month, normalised from any channel report.
 * Amounts in INR. Units are whole units of the CHANNEL listing (a "pack of 2" listing = 1 unit here;
 * the SKU mapping multiplies it into product units).
 *
 * settlementAmount  money the channel pays you, after its fees, before ads
 * taxCredits        GST/TCS/TDS the channel deducted that you can claim back
 * adsAmount         ad spend for this listing (positive number = cost)
 * adsIncludesGst    true if adsAmount includes GST (Meesho), false if not (Flipkart ads report)
 */
public record ParsedLine(
        String channelSku,
        String title,
        int grossUnits,
        int cancelledUnits,
        int rtoUnits,
        int customerReturnUnits,
        int dispatchedUnits,
        int netUnits,
        BigDecimal salesAmount,
        BigDecimal marketplaceFees,
        BigDecimal settlementAmount,
        BigDecimal taxCredits,
        BigDecimal pendingAmount,
        BigDecimal adsAmount,
        boolean adsIncludesGst) {
}
