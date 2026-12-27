package com.ek.app.pnl.parse;

import java.math.BigDecimal;
import java.util.List;

/**
 * @param detectedPeriod period found inside the file (e.g. "2026-11-01 to 2026-11-30"), or null
 * @param lines          one line per channel SKU / catalog
 * @param warnings       anything odd found while reading
 * @param summaryAds     month ad cost (positive, ex GST) read from the report's own summary, or null if the file has none
 * @param summaryCredits month Input Tax Credits (GST + TCS + TDS you can claim back) from the report's own summary, or null
 */
public record ParseResult(String detectedPeriod, List<ParsedLine> lines, List<String> warnings, BigDecimal summaryAds,
        BigDecimal summaryCredits) {

    public ParseResult(String detectedPeriod, List<ParsedLine> lines, List<String> warnings) {
        this(detectedPeriod, lines, warnings, null, null);
    }
}
