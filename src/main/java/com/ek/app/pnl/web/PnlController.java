package com.ek.app.pnl.web;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RequestPart;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.ek.app.pnl.db.ChannelSkuMap;
import com.ek.app.pnl.db.ItemCost;
import com.ek.app.pnl.db.PnlExpense;
import com.ek.app.pnl.service.PnlMasterDataService;
import com.ek.app.pnl.service.PnlMasterDataService.MappingItem;
import com.ek.app.pnl.service.PnlReportService;
import com.ek.app.pnl.service.PnlUploadService;

import lombok.RequiredArgsConstructor;

/**
 * Monthly P&L API (ADMIN, under the existing /api/** rule).
 *
 *  POST /api/pnl/upload                      multipart: file, channel, type, month[, force]
 *       FLIPKART + SALES          Flipkart Seller Hub "Profit & Loss Report" (.xlsx)
 *       FLIPKART + ADS            Flipkart Ads report (.csv)
 *       MEESHO   + CATALOG_PROFIT Meesho catalog summary (.csv)
 *  GET  /api/pnl/report?month=2026-11        JSON
 *  GET  /api/pnl/report.xlsx?month=2026-11   Excel
 *  mappings, costs, expenses: see methods below
 */
@RestController
@RequestMapping("/api/pnl")
@RequiredArgsConstructor
public class PnlController {

    private final PnlUploadService uploadService;
    private final PnlMasterDataService masterData;
    private final PnlReportService reportService;

    // ------------------------------------------------------------------ upload + report

    @PostMapping(value = "/upload", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> upload(@RequestPart("file") MultipartFile file,
            @RequestParam String channel, @RequestParam String type, @RequestParam String month,
            @RequestParam(defaultValue = "false") boolean force) throws IOException {
        if (file.isEmpty()) throw new IllegalArgumentException("The file is empty");
        Map<String, Object> result = uploadService.upload(channel, type, month, file.getOriginalFilename(), file.getInputStream(), force);
        reportService.refreshGst(month);
        return result;
    }

    /** Recomputes gst_rate and gst_amount on pnl_channel_line. month is optional (default: every month). */
    @PostMapping("/gst/refresh")
    public Map<String, Object> refreshGst(@RequestParam(required = false) String month) {
        return Map.of("rowsUpdated", reportService.refreshGst(month));
    }

    /** Months that have uploaded reports, newest first: ["2026-11","2026-10"]. */
    @GetMapping("/months")
    public List<String> months() {
        return masterData.months();
    }

    /**
     * Monthly totals for a range, oldest first, only for months that have uploaded reports (a month without
     * one is simply absent, never a row of zeros). from and to look like 2026-04. At most 24 months at a time.
     */
    @GetMapping("/trend")
    public List<PnlReportService.TrendRow> trend(@RequestParam String from, @RequestParam String to) {
        java.time.YearMonth a = java.time.YearMonth.parse(from.trim());
        java.time.YearMonth b = java.time.YearMonth.parse(to.trim());
        if (b.isBefore(a)) throw new IllegalArgumentException("to must not be before from");
        if (java.time.temporal.ChronoUnit.MONTHS.between(a, b) > 23) throw new IllegalArgumentException("Ask for at most 24 months at a time");
        List<String> months = masterData.months().stream()
                .filter(m -> {
                    java.time.YearMonth y = java.time.YearMonth.parse(m);
                    return !y.isBefore(a) && !y.isAfter(b);
                })
                .sorted()
                .toList();
        return reportService.trend(months);
    }

    @GetMapping("/report")
    public PnlReportService.Report report(@RequestParam String month) {
        return reportService.build(month);
    }

    @GetMapping("/report.xlsx")
    public ResponseEntity<byte[]> reportExcel(@RequestParam String month) throws IOException {
        byte[] bytes = reportService.excel(month);
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"pnl-" + month + ".xlsx\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(bytes);
    }

    // ------------------------------------------------------------------ SKU mapping

    public record MappingRequest(String channel, String channelSku, List<MappingItem> items) {
    }

    @GetMapping("/mappings")
    public List<ChannelSkuMap> mappings(@RequestParam(required = false) String channel) {
        return masterData.mappings(channel);
    }

    /** Body: {"channel":"FLIPKART","channelSku":"EK_AIRCRAFT_MULTI_Pack_of_2","items":[{"itemSku":"EK-AIRCRAFT","qty":2}]} */
    @PutMapping("/mappings")
    public List<ChannelSkuMap> setMapping(@RequestBody MappingRequest req) {
        if (req.channel() == null || req.channelSku() == null || req.items() == null) {
            throw new IllegalArgumentException("channel, channelSku and items are required");
        }
        List<ChannelSkuMap> saved = masterData.setMapping(req.channel(), req.channelSku(), req.items());
        reportService.refreshGst(null);
        return saved;
    }

    /** CSV: channel,channel_sku,item_sku,qty  (fill in the template below and upload it back). */
    @PostMapping(value = "/mappings/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> importMappings(@RequestPart("file") MultipartFile file) throws IOException {
        Map<String, Object> result = masterData.importMappings(file.getInputStream());
        reportService.refreshGst(null);
        return result;
    }

    @GetMapping("/mappings/template")
    public ResponseEntity<byte[]> mappingTemplate(@RequestParam(required = false) String month,
            @RequestParam(defaultValue = "false") boolean onlyUnmapped) {
        return csvFile("sku-mapping" + (month == null ? "" : "-" + month) + ".csv",
                masterData.mappingTemplateCsv(month, onlyUnmapped));
    }

    // ------------------------------------------------------------------ cost prices

    /**
     * Send either costPrice (one final number), or purchasePrice with optional purchaseGst and packingCost.
     * With purchasePrice the server adds the parts up and ignores costPrice.
     */
    public record CostRequest(String itemSku, String itemName, BigDecimal costPrice, BigDecimal purchasePrice,
            BigDecimal purchaseGst, BigDecimal packingCost, BigDecimal saleGstRate, String effectiveFrom) {
    }

    @GetMapping("/costs")
    public List<ItemCost> costs() {
        return masterData.costs();
    }

    /** Body: {"itemSku":"EK-EBOOK-T1","itemName":"Sound book","costPrice":92.5,"saleGstRate":18,"effectiveFrom":"2026-11-01"} */
    @PutMapping("/costs")
    public ItemCost setCost(@RequestBody CostRequest req) {
        LocalDate from = null;
        if (req.effectiveFrom() != null && !req.effectiveFrom().isBlank()) {
            try {
                from = LocalDate.parse(req.effectiveFrom());
            } catch (DateTimeParseException e) {
                throw new IllegalArgumentException("effectiveFrom must look like 2026-11-01");
            }
        }
        ItemCost saved = masterData.setCost(req.itemSku(), req.itemName(), req.costPrice(), req.purchasePrice(), req.purchaseGst(),
                req.packingCost(), req.saleGstRate(), from);
        reportService.refreshGst(null);
        return saved;
    }

    /** Deletes a product and its cost history. 409 while marketplace listings still use it, unless force=true. */
    @DeleteMapping("/costs")
    public Map<String, Object> deleteCost(@RequestParam("itemSku") String itemSku,
            @RequestParam(value = "force", defaultValue = "false") boolean force) {
        Map<String, Object> result = masterData.deleteProduct(itemSku, force);
        reportService.refreshGst(null);
        return result;
    }

    /** CSV: item_sku,item_name,purchase_price,purchase_gst,packing_cost,sale_gst_rate,effective_from (or cost_price instead of the first three money columns) */
    @PostMapping(value = "/costs/import", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Map<String, Object> importCosts(@RequestPart("file") MultipartFile file) throws IOException {
        Map<String, Object> result = masterData.importCosts(file.getInputStream());
        reportService.refreshGst(null);
        return result;
    }

    // ------------------------------------------------------------------ expenses

    public record ExpenseRequest(String month, PnlExpense.Kind kind, String category, BigDecimal amount, String note) {
    }

    @GetMapping("/expenses")
    public List<PnlExpense> expenses(@RequestParam String month) {
        return masterData.expenses(month);
    }

    /** Body: {"month":"2026-11","kind":"FIXED_MONTHLY","category":"Rent","amount":15000} or kind PER_UNIT for packaging etc. */
    @PostMapping("/expenses")
    public PnlExpense addExpense(@RequestBody ExpenseRequest req) {
        if (req.month() == null) throw new IllegalArgumentException("month is required");
        return masterData.addExpense(req.month(), req.kind(), req.category(), req.amount(), req.note());
    }

    /** Body like POST /expenses (the month cannot be changed). */
    @PutMapping("/expenses/{id}")
    public PnlExpense updateExpense(@PathVariable Long id, @RequestBody ExpenseRequest req) {
        return masterData.updateExpense(id, req.kind(), req.category(), req.amount(), req.note());
    }

    @DeleteMapping("/expenses/{id}")
    public ResponseEntity<Void> deleteExpense(@PathVariable Long id) {
        masterData.deleteExpense(id);
        return ResponseEntity.noContent().build();
    }

    /** Start a new month with last month's expenses: POST /api/pnl/expenses/copy?from=2026-11&to=2026-12 */
    @PostMapping("/expenses/copy")
    public List<PnlExpense> copyExpenses(@RequestParam String from, @RequestParam String to) {
        return masterData.copyExpenses(from, to);
    }

    // ------------------------------------------------------------------ errors

    @ExceptionHandler({ IllegalArgumentException.class, DateTimeParseException.class })
    public ResponseEntity<Map<String, String>> badRequest(Exception e) {
        return ResponseEntity.badRequest().body(Map.of("error", String.valueOf(e.getMessage())));
    }

    private static ResponseEntity<byte[]> csvFile(String name, String body) {
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + name + "\"")
                .contentType(MediaType.parseMediaType("text/csv; charset=utf-8"))
                .body(body.getBytes(StandardCharsets.UTF_8));
    }
}
