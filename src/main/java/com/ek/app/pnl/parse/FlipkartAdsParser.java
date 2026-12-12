package com.ek.app.pnl.parse;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.springframework.stereotype.Component;

/**
 * Flipkart Ads report (.csv): two "Start Time"/"End Time" lines, then one row per
 * campaign + ad group + SKU. Rows are summed per SKU. "Ad Spend" is taken as excluding GST.
 */
@Component
public class FlipkartAdsParser {

    public ParseResult parse(InputStream in) throws IOException {
        List<List<String>> rows = SimpleCsv.read(in);
        List<String> warnings = new ArrayList<>();
        String start = null;
        String end = null;
        int headerRow = -1;
        for (int i = 0; i < rows.size(); i++) {
            String first = rows.get(i).get(0).trim().toLowerCase(Locale.ROOT);
            if (first.equals("start time") && rows.get(i).size() > 1) start = rows.get(i).get(1).trim();
            if (first.equals("end time") && rows.get(i).size() > 1) end = rows.get(i).get(1).trim();
            if (first.equals("campaign id")) {
                headerRow = i;
                break;
            }
        }
        if (headerRow < 0) throw new IllegalArgumentException("Not a Flipkart ads report: 'Campaign ID' header not found");

        List<String> header = rows.get(headerRow);
        int cSku = find(header, "sku id");
        int cName = find(header, "product name");
        int cSpend = find(header, "ad spend");

        Map<String, BigDecimal> spend = new LinkedHashMap<>();
        Map<String, String> names = new LinkedHashMap<>();
        for (int i = headerRow + 1; i < rows.size(); i++) {
            List<String> r = rows.get(i);
            if (r.size() <= Math.max(cSku, cSpend)) {
                warnings.add("Skipped short row " + (i + 1));
                continue;
            }
            String sku = r.get(cSku).trim();
            if (sku.isEmpty()) continue;
            spend.merge(sku, Num.dec(r.get(cSpend)), BigDecimal::add);
            if (cName >= 0 && cName < r.size()) names.putIfAbsent(sku, r.get(cName).trim());
        }

        List<ParsedLine> lines = new ArrayList<>();
        spend.forEach((sku, amt) -> lines.add(new ParsedLine(sku, names.get(sku), 0, 0, 0, 0, 0, 0,
                BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO, amt, false)));
        String period = (start == null && end == null) ? null : (start + " to " + end);
        return new ParseResult(period, lines, warnings);
    }

    private static int find(List<String> header, String name) {
        for (int i = 0; i < header.size(); i++) {
            if (header.get(i).trim().toLowerCase(Locale.ROOT).equals(name)) return i;
        }
        throw new IllegalArgumentException("Flipkart ads column not found: '" + name + "'");
    }
}
