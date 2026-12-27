package com.ek.app.pnl.parse;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.springframework.stereotype.Component;

/**
 * Flipkart Seller Hub "Profit & Loss Report" (.xlsx), sheet "SKU-level P&L".
 * The sheet has a two-row header: group names on row 1, breakup names on row 2.
 * Columns are found by name, so Flipkart re-ordering columns does not break this.
 * Ads are NOT in the SKU sheet; they come from the separate ads report.
 */
@Component
public class FlipkartPnlParser {

    private static final String SHEET = "SKU-level P&L";
    private final DataFormatter fmt = new DataFormatter(Locale.ENGLISH);

    public ParseResult parse(InputStream in) throws IOException {
        try (Workbook wb = WorkbookFactory.create(in)) {
            Sheet sheet = wb.getSheet(SHEET);
            if (sheet == null) {
                throw new IllegalArgumentException("Not a Flipkart P&L report: sheet '" + SHEET + "' not found");
            }
            List<String> warnings = new ArrayList<>();
            Map<String, Integer> col = headerIndex(sheet.getRow(0), sheet.getRow(1));

            int cSku = need(col, "sku id");
            int cGross = need(col, "gross units (#)");
            int cRto = need(col, "rto (logistics return)");
            int cRvp = need(col, "rvp (customer return)");
            int cCancel = need(col, "cancellations");
            int cNet = need(col, "net units (#)");
            int cSales = need(col, "accounted net sales (seller price)");
            int cFees = need(col, "total expenses (inr)");
            int cBank = need(col, "bank settlement [projected] (inr)");
            int cItc = need(col, "input tax credits (inr)");
            Integer cPending = col.get("amount pending (inr)");

            List<ParsedLine> lines = new ArrayList<>();
            for (int r = 2; r <= sheet.getLastRowNum(); r++) {
                Row row = sheet.getRow(r);
                if (row == null) continue;
                String sku = text(row.getCell(cSku));
                if (sku.isBlank()) continue;
                int gross = Num.units(value(row.getCell(cGross)));
                int cancelled = Num.units(value(row.getCell(cCancel)));
                lines.add(new ParsedLine(
                        sku.trim(), null,
                        gross,
                        cancelled,
                        Num.units(value(row.getCell(cRto))),
                        Num.units(value(row.getCell(cRvp))),
                        gross - cancelled,
                        Num.units(value(row.getCell(cNet))),
                        Num.dec(value(row.getCell(cSales))),
                        Num.dec(value(row.getCell(cFees))),
                        Num.dec(value(row.getCell(cBank))),
                        Num.dec(value(row.getCell(cItc))),
                        cPending == null ? BigDecimal.ZERO : Num.dec(value(row.getCell(cPending))),
                        BigDecimal.ZERO,
                        false));
            }
            if (lines.isEmpty()) warnings.add("No SKU rows found in '" + SHEET + "'");
            return new ParseResult(period(wb), lines, warnings, summaryAds(wb), summaryCredits(wb));
        } catch (IOException | IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("Could not read the Flipkart P&L file: " + e.getMessage(), e);
        }
    }

    /** Builds "column name -> index". Row 2 (breakup) wins over row 1 (group); first occurrence wins. */
    private Map<String, Integer> headerIndex(Row top, Row sub) {
        Map<String, Integer> map = new HashMap<>();
        int last = Math.max(top == null ? 0 : top.getLastCellNum(), sub == null ? 0 : sub.getLastCellNum());
        for (int c = 0; c < last; c++) {
            String t = top == null ? "" : text(top.getCell(c));
            String s = sub == null ? "" : text(sub.getCell(c));
            for (String name : new String[] { s, t }) {
                String key = norm(name);
                if (!key.isEmpty()) map.putIfAbsent(key, c);
            }
        }
        return map;
    }

    /**
     * The Overall Summary sheet lists what Flipkart really deducted for ads in the month, inside collapsed
     * (hidden) rows. That is the cash taken from the payout, so it is the figure to use. Returns a positive cost,
     * or null when the sheet or the row is missing.
     */
    private BigDecimal summaryAds(Workbook wb) {
        Sheet s = wb.getSheet("Overall Summary");
        if (s == null) return null;
        BigDecimal total = null;
        BigDecimal google = BigDecimal.ZERO;
        for (Row row : s) {
            Cell label = row.getCell(0) != null ? row.getCell(0) : row.getCell(1);
            if (label == null) continue;
            String key = norm(text(label).replace("\u2022", ""));
            if (!key.equals("ads") && !key.equals("google ads")) continue;
            Cell amount = row.getCell(label.getColumnIndex() + 1);
            if (amount == null) continue;
            BigDecimal v = Num.dec(value(amount)).abs();
            if (key.equals("ads")) total = total == null ? v : total.add(v);
            else google = google.add(v);
        }
        // Without an "Ads" row the file says nothing about ads: never turn that into "zero ads".
        return total == null ? null : total.add(google);
    }

    /** Input Tax Credits for the month (GST + TCS + TDS), from the Overall Summary. Null when the row is missing. */
    private BigDecimal summaryCredits(Workbook wb) {
        Sheet s = wb.getSheet("Overall Summary");
        if (s == null) return null;
        for (Row row : s) {
            Cell label = row.getCell(0) != null ? row.getCell(0) : row.getCell(1);
            if (label == null || !norm(text(label)).equals("input tax credits")) continue;
            Cell amount = row.getCell(label.getColumnIndex() + 1);
            if (amount != null) return Num.dec(value(amount)).abs();
        }
        return null;
    }

    private String period(Workbook wb) {
        Sheet s = wb.getSheet("Overall Summary");
        if (s == null) return null;
        for (Row row : s) {
            for (Cell cell : row) {
                if (norm(text(cell)).startsWith("orders recieved during") || norm(text(cell)).startsWith("orders received during")) {
                    Cell next = row.getCell(cell.getColumnIndex() + 1);
                    return next == null ? null : text(next).trim();
                }
            }
        }
        return null;
    }

    private static int need(Map<String, Integer> col, String name) {
        Integer i = col.get(name);
        if (i == null) {
            throw new IllegalArgumentException("Flipkart P&L column not found: '" + name + "'. Has the report format changed?");
        }
        return i;
    }

    private Object value(Cell cell) {
        if (cell == null) return null;
        CellType t = cell.getCellType() == CellType.FORMULA ? cell.getCachedFormulaResultType() : cell.getCellType();
        return t == CellType.NUMERIC ? (Object) cell.getNumericCellValue() : fmt.formatCellValue(cell);
    }

    private String text(Cell cell) {
        return cell == null ? "" : fmt.formatCellValue(cell);
    }

    static String norm(String s) {
        return s == null ? "" : s.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }
}
