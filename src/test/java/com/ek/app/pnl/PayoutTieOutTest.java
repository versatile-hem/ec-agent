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

/**
 * The page's chain Sales - fees - ads = Final Settlement Payout must equal what each marketplace itself pays:
 * Meesho's "Final Payout" and Flipkart's "Bank Settlement". Tax credits then add back everything claimable.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DisplayName("Final settlement payout ties to the marketplace")
class PayoutTieOutTest {

    @Autowired MockMvc mvc;
    @Autowired AccountService accounts;
    @Autowired JwtService jwt;
    @Autowired ObjectMapper json;

    private String seller(String email) {
        accounts.signInWithGoogle(email, "sub-" + email, "T", null);
        return "Bearer " + jwt.generateToken(email, List.of(new SimpleGrantedAuthority("ROLE_SELLER")));
    }

    private void upload(String t, String channel, String type, String month, String name, byte[] bytes) throws Exception {
        mvc.perform(multipart("/api/pnl/upload").file(new MockMultipartFile("file", name, "application/octet-stream", bytes))
                .param("channel", channel).param("type", type).param("month", month).header("Authorization", t)).andExpect(status().isOk());
    }

    /** sales, fees (sales - settlement + credits, as the page works it out), ads, credits, payout for one channel. */
    private double[] chain(String t, String month, String channel) throws Exception {
        JsonNode r = json.readTree(mvc.perform(get("/api/pnl/report").param("month", month).header("Authorization", t))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        JsonNode c = r.at("/byChannel/" + channel);
        double credits = 0;
        for (JsonNode l : r.get("listings")) if (channel.equals(l.get("channel").asText())) credits += l.get("taxCredits").asDouble();
        credits += c.path("taxCreditsUnallocated").asDouble(0);
        double sales = c.get("salesAmount").asDouble();
        double fees = sales - c.get("settlement").asDouble() + credits;
        double ads = c.get("ads").asDouble();
        return new double[] { sales, fees, ads, credits, sales - fees - ads };
    }

    @Test
    void meeshoPayoutEqualsTheFilesFinalPayoutAndTheTaxIsCountedOnce() throws Exception {
        String t = seller("tie1@example.com");
        // A 1000, C -100, D -10 (tax withheld), G -118 (ads 100 + GST 18)  =>  Final payout 772
        String head = "\"Catalog ID\",\"Ready To Ship Orders\",\"Ready To Ship Order Value\",\"In Transit Orders\",\"In Transit Order Value\","
                + "\"Delivered Orders\",\"Delivered Order Value\",\"Cancelled Orders\",\"Cancelled Order Value\",\"Returned Orders\","
                + "\"Returned Order Value\",\"RTO Orders\",\"RTO Order Value\",\"Exchanged Orders\",\"Exchanged Order Value\",\"Total Orders\","
                + "\"Total Orders Payout (A)\",\"Commission (B)\",\"Return Shipping Fee (C)\",\"Tax Component (D)\",\"Exchanged Orders\","
                + "\"Exchange Shipping Fee (E)\",\"Claims Accepted\",\"Claims Value (F)\",\"Ads Cost + Ads GST (G)\",\"Final Payout (A+B+C+D+E+F+G)\"\n";
        String row = "\"CAT1\",\"0\",\"0\",\"0\",\"0\",\"10\",\"1000.00\",\"0\",\"0\",\"0\",\"0\",\"0\",\"0\",\"0\",\"0\",\"10\","
                + "\"1000.00\",\"0.00\",\"-100.00\",\"-10.00\",\"0\",\"0.00\",\"0\",\"0\",\"-118.00\",\"772.00\"\n";
        upload(t, "MEESHO", "CATALOG_PROFIT", "2035-01", "3254945_catalog_summary_2035-01-01_2035-01-31.csv", (head + row).getBytes());
        double[] c = chain(t, "2035-01", "MEESHO");
        assertEquals(1000.00, c[0], 0.01, "sales");
        assertEquals(110.00, c[1], 0.01, "fees: return shipping 100 plus the 10 tax withheld");
        assertEquals(118.00, c[2], 0.01, "ads as Meesho deducted them, GST included");
        assertEquals(772.00, c[4], 0.01, "equals the file's Final Payout");
        assertEquals(28.00, c[3], 0.01, "credits: 10 TCS/TDS plus 18 GST inside the ads, each once");
    }

    @Test
    void flipkartPayoutEqualsTheReportsBankSettlement() throws Exception {
        String t = seller("tie2@example.com");
        upload(t, "FLIPKART", "SALES", "2035-02", "pnl.xlsx", pnl());
        double[] c = chain(t, "2035-02", "FLIPKART");
        assertEquals(1000.00, c[0], 0.01, "sales");
        assertEquals(130.00, c[1], 0.01, "fees: 100 in the SKU sheet plus 30 more tax Flipkart withholds");
        assertEquals(150.00, c[2], 0.01, "ads from the summary");
        assertEquals(720.00, c[4], 0.01, "equals the report's Bank Settlement");
        assertEquals(40.00, c[3], 0.01, "equals the report's Input Tax Credits");
    }

    @Test
    void flipkartListingsKeepTheFilesOwnFeesAndTheExtraTaxStaysOnTheChannel() throws Exception {
        String t = seller("tie3@example.com");
        upload(t, "FLIPKART", "SALES", "2035-02", "pnl.xlsx", pnl());
        JsonNode r = json.readTree(mvc.perform(get("/api/pnl/report").param("month", "2035-02").header("Authorization", t))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString());
        double listingFees = 0, listingCredits = 0;
        for (JsonNode l : r.get("listings")) {
            listingFees += l.get("salesAmount").asDouble() - l.get("settlement").asDouble() + l.get("taxCredits").asDouble();
            listingCredits += l.get("taxCredits").asDouble();
        }
        assertEquals(100.00, listingFees, 0.01, "listing fees add up to what the SKU sheet says, no share of the extra tax");
        assertEquals(30.00, r.at("/byChannel/FLIPKART/taxCreditsUnallocated").asDouble(), 0.01, "the extra tax is carried at channel level");
        assertEquals(10.00, listingCredits, 0.01, "listing credits are the SKU sheet's own");
    }

    private static byte[] pnl() throws Exception {
        try (Workbook wb = new XSSFWorkbook()) {
            Sheet sum = wb.createSheet("Overall Summary");
            put(sum, 4, "Orders Recieved During:", "2035-02-01 to 2035-02-28");
            put(sum, 40, "\u2022 Ads", -150.0);
            put(sum, 53, "Bank Settlement (Projected)", 720.0);
            put(sum, 54, "Input Tax Credits", 40.0);
            Sheet sku = wb.createSheet("SKU-level P&L");
            sku.createRow(0);
            String[] h = { "SKU ID", "Gross Units (#)", "RTO (Logistics Return)", "RVP (Customer Return)", "Cancellations",
                    "Net Units (#)", "Accounted Net Sales (Seller Price)", "Total Expenses (INR)",
                    "Bank Settlement [Projected] (INR)", "Input Tax Credits (INR)" };
            Row sub = sku.createRow(1);
            for (int i = 0; i < h.length; i++) sub.createCell(i).setCellValue(h[i]);
            Row row = sku.createRow(2);
            row.createCell(0).setCellValue("EK_F");
            double[] v = { 10, 0, 0, 0, 10, 1000, -100, 900, 10 };
            for (int i = 0; i < v.length; i++) row.createCell(i + 1).setCellValue(v[i]);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            wb.write(out);
            return out.toByteArray();
        }
    }

    private static void put(Sheet s, int idx, String label, Object value) {
        Row row = s.createRow(idx);
        row.createCell(0).setCellValue(label);
        if (value instanceof Number n) row.createCell(1).setCellValue(n.doubleValue());
        else row.createCell(1).setCellValue(value.toString());
    }
}
