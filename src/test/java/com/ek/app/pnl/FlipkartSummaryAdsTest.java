package com.ek.app.pnl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.multipart;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayOutputStream;
import java.util.List;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import com.ek.app.account.AccountService;
import com.ek.app.security.JwtService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

/** The month's Flipkart ad cost is what the P&L report says Flipkart deducted; the ads CSV only shares it out. */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("Flipkart ads from the P&L summary")
class FlipkartSummaryAdsTest {

    @Autowired MockMvc mvc;
    @Autowired AccountService accounts;
    @Autowired JwtService jwt;
    @Autowired ObjectMapper json;

    private String seller(String email) {
        accounts.signInWithGoogle(email, "sub-" + email, "T", null);
        return "Bearer " + jwt.generateToken(email, List.of(new SimpleGrantedAuthority("ROLE_SELLER")));
    }

    private void upload(String token, String type, String month, String name, String mime, byte[] bytes) throws Exception {
        mvc.perform(multipart("/api/pnl/upload").file(new MockMultipartFile("file", name, mime, bytes))
                .param("channel", "FLIPKART").param("type", type).param("month", month).header("Authorization", token))
                .andExpect(status().isOk());
    }

    private JsonNode flipkart(String token, String month) throws Exception {
        String body = mvc.perform(get("/api/pnl/report").param("month", month).header("Authorization", token))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString();
        return json.readTree(body);
    }

    @Test
    void reportAdTotalReplacesTheAdsCsvTotalAndIsSharedByTheCsv() throws Exception {
        String t = seller("fkads1@example.com");
        upload(t, "SALES", "2033-11", "pnl.xlsx", "application/octet-stream", pnl(true, "2033-11"));
        upload(t, "ADS", "2033-11", "ads.csv", "text/csv", csv("2033-11"));
        JsonNode r = flipkart(t, "2033-11");
        assertEquals(1000.00, r.at("/summary/ads").asDouble(), 0.01, "the P&L summary total, not the CSV's 500");
        assertEquals(1000.00, r.at("/settings/flipkartAds/amount").asDouble(), 0.01);
        assertEquals(500.00, r.at("/settings/flipkartAds/adsReportTotal").asDouble(), 0.01);
        assertEquals("ads report", r.at("/settings/flipkartAds/sharedBy").asText());
        double a = 0, b = 0;
        for (JsonNode l : r.get("listings")) {
            if ("EK_A".equals(l.get("channelSku").asText())) a = l.get("ads").asDouble();
            if ("EK_B".equals(l.get("channelSku").asText())) b = l.get("ads").asDouble();
        }
        assertEquals(600.00, a, 0.01, "EK_A had 300 of the 500, so 60% of 1000");
        assertEquals(400.00, b, 0.01);
    }

    @Test
    void withoutAnAdsCsvTheTotalIsSharedBySales() throws Exception {
        String t = seller("fkads2@example.com");
        upload(t, "SALES", "2033-12", "pnl.xlsx", "application/octet-stream", pnl(true, "2033-12"));
        JsonNode r = flipkart(t, "2033-12");
        assertEquals(1000.00, r.at("/summary/ads").asDouble(), 0.01);
        assertEquals("sales", r.at("/settings/flipkartAds/sharedBy").asText());
    }

    @Test
    void aFileWithoutAnAdsRowChangesNothing() throws Exception {
        String t = seller("fkads3@example.com");
        upload(t, "SALES", "2034-01", "pnl.xlsx", "application/octet-stream", pnl(false, "2034-01"));
        upload(t, "ADS", "2034-01", "ads.csv", "text/csv", csv("2034-01"));
        JsonNode r = flipkart(t, "2034-01");
        assertEquals(500.00, r.at("/summary/ads").asDouble(), 0.01, "no summary figure, so the ads report is used as before");
        assertEquals(true, r.at("/settings/flipkartAds").isMissingNode());
    }

    private static byte[] csv(String m) {
        return ("Start Time," + m + "-01\nEnd Time," + m + "-28\nCampaign ID,SKU ID,Product Name,Ad Spend\n"
                + "c1,EK_A,A,300\nc2,EK_B,B,200\n").getBytes();
    }

    private static byte[] pnl(boolean withAds, String m) throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sum = wb.createSheet("Overall Summary");
            Row p = sum.createRow(4);
            p.createCell(0).setCellValue("Orders Recieved During:");
            p.createCell(1).setCellValue(m + "-01 to " + m + "-28");
            if (withAds) {
                Row r = sum.createRow(40);
                r.createCell(0).setCellValue("\u2022 Ads");
                r.createCell(1).setCellValue(-1000.0);
            }
            Sheet sku = wb.createSheet("SKU-level P&L");
            sku.createRow(0);
            String[] h = { "SKU ID", "Gross Units (#)", "RTO (Logistics Return)", "RVP (Customer Return)", "Cancellations",
                    "Net Units (#)", "Accounted Net Sales (Seller Price)", "Total Expenses (INR)",
                    "Bank Settlement [Projected] (INR)", "Input Tax Credits (INR)" };
            Row sub = sku.createRow(1);
            for (int i = 0; i < h.length; i++) sub.createCell(i).setCellValue(h[i]);
            String[] skus = { "EK_A", "EK_B" };
            double[] sales = { 3000, 1000 };
            for (int k = 0; k < 2; k++) {
                Row row = sku.createRow(2 + k);
                row.createCell(0).setCellValue(skus[k]);
                double[] v = { 10, 0, 0, 0, 10, sales[k], -100, sales[k] - 100, 0 };
                for (int i = 0; i < v.length; i++) row.createCell(i + 1).setCellValue(v[i]);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            wb.write(out);
            return out.toByteArray();
        }
    }
}
