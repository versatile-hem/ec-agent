package com.ek.app.pnl.parse;

import java.util.List;

/**
 * @param detectedPeriod period found inside the file (e.g. "2026-11-01 to 2026-11-30"), or null
 * @param lines          one line per channel SKU / catalog
 * @param warnings       anything odd found while reading
 */
public record ParseResult(String detectedPeriod, List<ParsedLine> lines, List<String> warnings) {
}
