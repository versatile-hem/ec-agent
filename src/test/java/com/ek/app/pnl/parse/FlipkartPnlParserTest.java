package com.ek.app.pnl.parse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

/** The ad total hidden in Flipkart's Overall Summary sheet is what Flipkart really deducted. */
class FlipkartPnlParserTest {

    private final FlipkartPnlParser parser = new FlipkartPnlParser();

    @Test
    void readsTheAdTotalFromCollapsedRowsOfTheOverallSummary() throws Exception {
        byte[] file = workbook(true);
        ParseResult r = parser.parse(new ByteArrayInputStream(file));
        assertEquals(0, new BigDecimal("38442.37").compareTo(r.summaryAds()));
        assertEquals(1, r.lines().size());
        assertEquals("2026-11-01 to 2026-11-30", r.detectedPeriod());
    }

    @Test
    void noSummaryRowMeansNoAdTotal() throws Exception {
        ParseResult r = parser.parse(new ByteArrayInputStream(workbook(false)));
        assertNull(r.summaryAds());
    }

    private static byte[] workbook(boolean withAds) throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sum = wb.createSheet("Overall Summary");
            put(sum, 4, "Orders Recieved During:", "2026-11-01 to 2026-11-30");
            put(sum, 22, "Total Expenses", -76644.07);
            put(sum, 26, "\u2022 Reverse Shipping Fee", -28805.0);
            if (withAds) put(sum, 40, "\u2022 Ads", -38442.37);
            put(sum, 41, "\u2022 Google Ads", 0.0);
            put(sum, 43, "\u2022 Taxes (GST)", -7674.114);
            for (int i = 24; i <= 46; i++) if (sum.getRow(i) != null) { sum.getRow(i).setZeroHeight(true); }

            Sheet sku = wb.createSheet("SKU-level P&L");
            String[] h = { "SKU ID", "Gross Units (#)", "RTO (Logistics Return)", "RVP (Customer Return)", "Cancellations",
                    "Net Units (#)", "Accounted Net Sales (Seller Price)", "Total Expenses (INR)",
                    "Bank Settlement [Projected] (INR)", "Input Tax Credits (INR)" };
            Row top = sku.createRow(0);
            Row sub = sku.createRow(1);
            for (int i = 0; i < h.length; i++) sub.createCell(i).setCellValue(h[i]);
            Row row = sku.createRow(2);
            row.createCell(0).setCellValue("EK_X");
            double[] v = { 10, 1, 0, 1, 8, 800, -100, 700, 20 };
            for (int i = 0; i < v.length; i++) row.createCell(i + 1).setCellValue(v[i]);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            wb.write(out);
            return out.toByteArray();
        }
    }

    private static void put(Sheet s, int rowIdx, String label, Object value) {
        Row row = s.createRow(rowIdx);
        row.createCell(0).setCellValue(label);
        if (value instanceof Number n) row.createCell(1).setCellValue(n.doubleValue());
        else row.createCell(1).setCellValue(value.toString());
    }
}
