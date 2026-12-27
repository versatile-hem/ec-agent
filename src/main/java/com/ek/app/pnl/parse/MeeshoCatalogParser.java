package com.ek.app.pnl.parse;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import org.springframework.stereotype.Component;

/**
 * Meesho "catalog summary" (.csv): one row per Catalog ID.
 * Order status columns are exclusive buckets (ready to ship, in transit, delivered, cancelled,
 * returned, RTO, exchanged) that add up to Total Orders. One order is treated as one listing unit.
 * Net sold = Delivered (Payout A equals the delivered order value). Exchanged orders count as
 * dispatched (they used shipping) but not as sold, since Meesho pays nothing extra for them.
 *
 * settlement = Final Payout - Ads (G)                           i.e. A+B+C+D+E+F: what Meesho pays before ads,
 *                                                              already net of the tax it withholds (like Flipkart's SKU sheet)
 * taxCredits = -(Tax Component D)                              (TCS/TDS withheld, claimable: added back once, in the report)
 * ads        = -(Ads Cost + Ads GST G)                         (includes GST)
 */
@Component
public class MeeshoCatalogParser {

    public ParseResult parse(InputStream in) throws IOException {
        List<List<String>> rows = SimpleCsv.read(in);
        if (rows.isEmpty()) throw new IllegalArgumentException("Empty Meesho file");
        List<String> h = rows.get(0);
        int cId = find(h, "catalog id");
        int cRts = find(h, "ready to ship orders");
        int cTransit = find(h, "in transit orders");
        int cDelivered = find(h, "delivered orders");
        int cDeliveredValue = find(h, "delivered order value");
        int cCancelled = find(h, "cancelled orders");
        int cReturned = find(h, "returned orders");
        int cRto = find(h, "rto orders");
        int cExchanged = find(h, "exchanged orders");          // first occurrence = order count
        int cTotal = find(h, "total orders");
        int cCommission = find(h, "commission (b)");
        int cReturnShip = find(h, "return shipping fee (c)");
        int cTax = find(h, "tax component (d)");
        int cExchangeShip = find(h, "exchange shipping fee (e)");
        int cClaims = find(h, "claims value (f)");
        int cAds = find(h, "ads cost + ads gst (g)");
        int cFinal = find(h, "final payout (a+b+c+d+e+f+g)");

        List<String> warnings = new ArrayList<>();
        List<ParsedLine> lines = new ArrayList<>();
        for (int i = 1; i < rows.size(); i++) {
            List<String> r = rows.get(i);
            if (r.size() < h.size() || r.get(cId).isBlank()) continue;
            int rts = Num.units(r.get(cRts));
            int transit = Num.units(r.get(cTransit));
            int delivered = Num.units(r.get(cDelivered));
            int cancelled = Num.units(r.get(cCancelled));
            int returned = Num.units(r.get(cReturned));
            int rto = Num.units(r.get(cRto));
            int exchanged = Num.units(r.get(cExchanged));
            int total = Num.units(r.get(cTotal));
            if (rts + transit > 0) {
                warnings.add("Catalog " + r.get(cId) + ": " + (rts + transit) + " orders not yet delivered (not counted as sold)");
            }

            BigDecimal tax = Num.dec(r.get(cTax));
            BigDecimal ads = Num.dec(r.get(cAds));
            BigDecimal finalPayout = Num.dec(r.get(cFinal));
            BigDecimal fees = Num.dec(r.get(cCommission)).add(Num.dec(r.get(cReturnShip)))
                    .add(Num.dec(r.get(cExchangeShip)));

            lines.add(new ParsedLine(
                    r.get(cId).trim(), null,
                    total,
                    cancelled,
                    rto,
                    returned,
                    delivered + returned + rto + exchanged + transit, // physically shipped
                    delivered,                                        // delivered and kept = net sold
                    Num.dec(r.get(cDeliveredValue)),
                    fees.add(Num.dec(r.get(cClaims))),
                    finalPayout.subtract(ads),
                    tax.negate(),
                    BigDecimal.ZERO,
                    ads.negate(),
                    true));
        }
        return new ParseResult(null, lines, warnings);
    }

    private static int find(List<String> header, String name) {
        for (int i = 0; i < header.size(); i++) {
            if (header.get(i).trim().toLowerCase(Locale.ROOT).equals(name)) return i;
        }
        throw new IllegalArgumentException("Meesho column not found: '" + name + "'. Has the report format changed?");
    }
}
