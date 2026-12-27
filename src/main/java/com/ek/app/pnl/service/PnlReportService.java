package com.ek.app.pnl.service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.ek.app.pnl.db.ChannelSkuMap;
import com.ek.app.pnl.db.ChannelSkuMapRepository;
import com.ek.app.pnl.db.ItemCost;
import com.ek.app.pnl.db.PnlChannelLine;
import com.ek.app.pnl.db.PnlChannelLineRepository;
import com.ek.app.pnl.db.PnlExpense;
import com.ek.app.pnl.db.PnlUpload;
import com.ek.app.pnl.db.PnlUploadRepository;

import lombok.RequiredArgsConstructor;

/**
 * Monthly profit per channel listing and per EarendelKids product.
 *
 *   profit = settlement (+ claimable tax credits)
 *          - ads
 *          - output GST on sales
 *          - product cost  (net units x cost of the mapped products)
 *          - return loss   (returned units x cost x pnl.return-loss-percent)
 *          - per-unit expenses x dispatched units
 *          - share of fixed monthly expenses (by net units, across all channels)
 */
@Service
@RequiredArgsConstructor
public class PnlReportService {

    private static final BigDecimal HUNDRED = BigDecimal.valueOf(100);

    private final PnlChannelLineRepository lineRepo;
    private final PnlUploadRepository uploadRepo;
    private final ChannelSkuMapRepository mapRepo;
    private final PnlMasterDataService masterData;
    private final com.ek.app.account.CurrentAccount currentAccount;

    @Value("${pnl.include-tax-credits:true}")
    private boolean includeTaxCredits;

    @Value("${pnl.deduct-output-gst:true}")
    private boolean deductOutputGst;

    @Value("${pnl.ads-gst-rate:18}")
    private BigDecimal adsGstRate;

    @Value("${pnl.return-loss-percent:0}")
    private BigDecimal returnLossPercent;

    // ------------------------------------------------------------------ result types

    public record ListingPnl(
            String channel, String channelSku, String title, String mappedTo, String mappingSource,
            int dispatchedUnits, int rtoUnits, int customerReturnUnits, int cancelledUnits, int netUnits,
            BigDecimal salesAmount, BigDecimal settlement, BigDecimal taxCredits, BigDecimal ads,
            BigDecimal outputGst, BigDecimal productCost, BigDecimal returnLoss, BigDecimal perUnitExpenses,
            BigDecimal fixedExpenseShare, BigDecimal profit, BigDecimal profitPerUnit, BigDecimal marginPercent,
            BigDecimal gstRate, List<String> issues) {
    }

    public record ProductPnl(
            String itemSku, String itemName, BigDecimal unitsSold, BigDecimal costPrice,
            BigDecimal settlement, BigDecimal ads, BigDecimal outputGst, BigDecimal productCost,
            BigDecimal expenses, BigDecimal profit, BigDecimal profitPerUnit) {
    }

    public record Report(
            String month, Map<String, Object> summary, Map<String, Map<String, Object>> byChannel,
            List<ListingPnl> listings, List<ProductPnl> products, List<Map<String, Object>> needsAttention,
            List<Map<String, Object>> uploads, Map<String, Object> settings) {
    }

    /** One month of the trend: the report's totals without its listings, so a year costs little to send. */
    public record TrendRow(String month, Map<String, Object> summary, Map<String, Map<String, Object>> byChannel) {
    }

    /** The totals of each of these months (oldest first as given), for the trend chart and the year-to-date cards. */
    public List<TrendRow> trend(List<String> months) {
        return months.stream().map(m -> {
            Report r = build(m);
            // a month whose upload produced no lines has no money keys; give the chart zeros, not holes
            Map<String, Object> summary = new LinkedHashMap<>(r.summary());
            for (String k : List.of("dispatchedUnits", "returnedUnits", "netUnits", "salesAmount", "settlement", "ads", "outputGst",
                    "productCost", "returnLoss", "perUnitExpenses", "fixedExpenseShare", "profit")) {
                summary.putIfAbsent(k, BigDecimal.ZERO);
            }
            return new TrendRow(m, summary, r.byChannel());
        }).toList();
    }

    // ------------------------------------------------------------------ calculation

    public Report build(String monthIn) {
        YearMonth ym = YearMonth.parse(monthIn.trim());
        String month = ym.toString();

        // 1. merge rows of all report types (sales + ads) per channel SKU
        Map<String, Agg> agg = new TreeMap<>();
        for (PnlChannelLine l : lineRepo.findByAccountIdAndMonth(currentAccount.id(), month)) {
            agg.computeIfAbsent(l.getChannel() + "|" + l.getChannelSku(), k -> new Agg(l.getChannel(), l.getChannelSku()))
                    .add(l);
        }

        Map<String, Object> adsNote = applyFlipkartSummaryAds(agg, month);
        BigDecimal unallocatedCredits = flipkartCreditsNotBySku(agg, month);

        Map<String, List<ChannelSkuMap>> maps = new LinkedHashMap<>();
        for (ChannelSkuMap m : mapRepo.findByAccountId(currentAccount.id())) {
            maps.computeIfAbsent(m.getChannel() + "|" + m.getChannelSku(), k -> new ArrayList<>()).add(m);
        }
        Map<String, ItemCost> costs = masterData.costsForMonth(ym);

        BigDecimal perUnitRate = BigDecimal.ZERO;
        BigDecimal fixedTotal = BigDecimal.ZERO;
        Map<String, BigDecimal> expenseBreakup = new LinkedHashMap<>();
        for (PnlExpense e : masterData.expenses(month)) {
            if (e.getKind() == PnlExpense.Kind.PER_UNIT) perUnitRate = perUnitRate.add(e.getAmount());
            else fixedTotal = fixedTotal.add(e.getAmount());
            expenseBreakup.merge(e.getKind() + " - " + e.getCategory(), e.getAmount(), BigDecimal::add);
        }
        int totalNet = agg.values().stream().mapToInt(a -> Math.max(0, a.net)).sum();

        List<ListingPnl> listings = new ArrayList<>();
        Map<String, ProductAcc> products = new TreeMap<>();
        List<Map<String, Object>> attention = new ArrayList<>();

        for (Agg a : agg.values()) {
            List<String> issues = new ArrayList<>();
            List<ChannelSkuMap> items = maps.get(a.channel + "|" + a.sku);
            String source = "MANUAL";
            if (items == null || items.isEmpty()) {
                if (costs.containsKey(a.sku)) { // channel SKU is itself an EarendelKids SKU
                    ChannelSkuMap auto = new ChannelSkuMap();
                    auto.setChannel(a.channel);
                    auto.setChannelSku(a.sku);
                    auto.setItemSku(a.sku);
                    auto.setQty(BigDecimal.ONE);
                    items = List.of(auto);
                    source = "AUTO (same SKU)";
                } else {
                    items = List.of();
                    source = "UNMAPPED";
                    issues.add("Not mapped to an EarendelKids SKU - product cost not counted");
                }
            }

            BigDecimal unitCost = BigDecimal.ZERO;
            BigDecimal gstWeighted = BigDecimal.ZERO;
            boolean gstMissing = false;
            List<BigDecimal> itemCosts = new ArrayList<>();
            StringBuilder mappedTo = new StringBuilder();
            for (ChannelSkuMap m : items) {
                ItemCost c = costs.get(m.getItemSku());
                BigDecimal cp = c == null ? BigDecimal.ZERO : c.getCostPrice();
                if (c == null) issues.add("No cost price for " + m.getItemSku() + " in " + month);
                if (c == null || c.getSaleGstRate() == null) gstMissing = true;
                BigDecimal lineCost = cp.multiply(m.getQty());
                itemCosts.add(lineCost);
                unitCost = unitCost.add(lineCost);
                BigDecimal rate = c == null || c.getSaleGstRate() == null ? BigDecimal.ZERO : c.getSaleGstRate();
                gstWeighted = gstWeighted.add(rate.multiply(lineCost.signum() == 0 ? m.getQty() : lineCost));
                if (mappedTo.length() > 0) mappedTo.append(" + ");
                mappedTo.append(m.getItemSku()).append(" x").append(m.getQty().stripTrailingZeros().toPlainString());
            }
            BigDecimal weightBase = unitCost.signum() == 0
                    ? items.stream().map(ChannelSkuMap::getQty).reduce(BigDecimal.ZERO, BigDecimal::add)
                    : unitCost;
            BigDecimal gstRate = weightBase.signum() == 0 ? BigDecimal.ZERO
                    : gstWeighted.divide(weightBase, 4, RoundingMode.HALF_UP);
            if (deductOutputGst && gstMissing && !items.isEmpty() && a.sales.signum() != 0) {
                issues.add("Sale GST % missing for a mapped SKU - output GST counted as 0");
            }

            BigDecimal settlement = a.settlement.add(includeTaxCredits ? a.taxCredits : BigDecimal.ZERO);
            BigDecimal ads = a.adsInclGst.signum() != 0 && includeTaxCredits
                    ? a.adsInclGst.multiply(HUNDRED).divide(HUNDRED.add(adsGstRate), 4, RoundingMode.HALF_UP)
                    : a.adsInclGst;
            ads = ads.add(a.adsExGst);
            BigDecimal outputGst = deductOutputGst && gstRate.signum() > 0
                    ? a.sales.multiply(gstRate).divide(HUNDRED.add(gstRate), 4, RoundingMode.HALF_UP)
                    : BigDecimal.ZERO;
            BigDecimal productCost = unitCost.multiply(BigDecimal.valueOf(a.net));
            BigDecimal returnLoss = unitCost.multiply(BigDecimal.valueOf(a.rto + a.rvp))
                    .multiply(returnLossPercent).divide(HUNDRED, 4, RoundingMode.HALF_UP);
            BigDecimal perUnit = perUnitRate.multiply(BigDecimal.valueOf(a.dispatched));
            BigDecimal fixedShare = totalNet == 0 || a.net <= 0 ? BigDecimal.ZERO
                    : fixedTotal.multiply(BigDecimal.valueOf(a.net)).divide(BigDecimal.valueOf(totalNet), 4, RoundingMode.HALF_UP);
            BigDecimal profit = settlement.subtract(ads).subtract(outputGst).subtract(productCost)
                    .subtract(returnLoss).subtract(perUnit).subtract(fixedShare);

            if (a.net <= 0 && ads.signum() > 0) issues.add("Ad spend with no net sales");
            if (profit.signum() < 0 && issues.isEmpty()) issues.add("Loss-making this month");

            // What the page shows ties to what the marketplace reports: ads as deducted (with GST), and the GST inside
            // them counted as a tax credit. Profit above already used the ad cost without that GST, so it is unchanged.
            BigDecimal adsAsDeducted = a.adsInclGst.add(a.adsExGst);
            BigDecimal adsGst = includeTaxCredits ? adsAsDeducted.subtract(ads) : BigDecimal.ZERO;

            ListingPnl lp = new ListingPnl(a.channel, a.sku, a.title, mappedTo.toString(), source,
                    a.dispatched, a.rto, a.rvp, a.cancelled, a.net,
                    r2(a.sales), r2(settlement.add(adsGst)), r2(a.taxCredits.add(adsGst)), r2(adsAsDeducted), r2(outputGst), r2(productCost),
                    r2(returnLoss), r2(perUnit), r2(fixedShare), r2(profit),
                    a.net > 0 ? r2(profit.divide(BigDecimal.valueOf(a.net), 4, RoundingMode.HALF_UP)) : null,
                    a.sales.signum() > 0 ? r2(profit.multiply(HUNDRED).divide(a.sales, 4, RoundingMode.HALF_UP)) : null,
                    r2(gstRate), issues);
            listings.add(lp);
            if (!issues.isEmpty()) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("channel", a.channel);
                m.put("channelSku", a.sku);
                m.put("netUnits", a.net);
                m.put("profit", r2(profit));
                m.put("issues", issues);
                attention.add(m);
            }

            // split this listing across its products by cost share (or qty when costs are missing)
            for (int i = 0; i < items.size(); i++) {
                ChannelSkuMap m = items.get(i);
                BigDecimal w = weightBase.signum() == 0 ? BigDecimal.ZERO
                        : (unitCost.signum() == 0 ? m.getQty() : itemCosts.get(i)).divide(weightBase, 6, RoundingMode.HALF_UP);
                ItemCost c = costs.get(m.getItemSku());
                ProductAcc p = products.computeIfAbsent(m.getItemSku(), k -> new ProductAcc(k, c));
                p.units = p.units.add(m.getQty().multiply(BigDecimal.valueOf(a.net)));
                p.settlement = p.settlement.add(settlement.multiply(w));
                p.ads = p.ads.add(ads.multiply(w));
                p.outputGst = p.outputGst.add(outputGst.multiply(w));
                p.productCost = p.productCost.add(productCost.multiply(w));
                p.expenses = p.expenses.add(returnLoss.add(perUnit).add(fixedShare).multiply(w));
                p.profit = p.profit.add(profit.multiply(w));
            }
        }

        listings.sort(Comparator.comparing(ListingPnl::profit));
        List<ProductPnl> productList = products.values().stream().map(ProductAcc::toPnl)
                .sorted(Comparator.comparing(ProductPnl::profit)).toList();

        // totals
        Map<String, Map<String, Object>> byChannel = new TreeMap<>();
        Map<String, BigDecimal> tot = new LinkedHashMap<>();
        int totDispatched = 0, totReturns = 0, totNet = 0;
        for (ListingPnl l : listings) {
            Map<String, Object> ch = byChannel.computeIfAbsent(l.channel(), k -> new LinkedHashMap<>());
            add(ch, "dispatchedUnits", l.dispatchedUnits());
            add(ch, "returnedUnits", l.rtoUnits() + l.customerReturnUnits());
            add(ch, "netUnits", l.netUnits());
            for (Map.Entry<String, BigDecimal> e : money(l).entrySet()) {
                ch.merge(e.getKey(), e.getValue(), (x, y) -> ((BigDecimal) x).add((BigDecimal) y));
                tot.merge(e.getKey(), e.getValue(), BigDecimal::add);
            }
            totDispatched += l.dispatchedUnits();
            totReturns += l.rtoUnits() + l.customerReturnUnits();
            totNet += l.netUnits();
        }
        if (unallocatedCredits.signum() > 0 && byChannel.containsKey(PnlUploadService.FLIPKART)) {
            byChannel.get(PnlUploadService.FLIPKART).put("taxCreditsUnallocated", unallocatedCredits);
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        if (unallocatedCredits.signum() > 0) summary.put("taxCreditsUnallocated", unallocatedCredits);
        summary.put("dispatchedUnits", totDispatched);
        summary.put("returnedUnits", totReturns);
        summary.put("netUnits", totNet);
        summary.putAll(tot);
        summary.put("fixedExpensesTotal", r2(fixedTotal));
        summary.put("perUnitExpenseRate", r2(perUnitRate));
        summary.put("fixedExpensePerNetUnit", totalNet == 0 ? null
                : r2(fixedTotal.divide(BigDecimal.valueOf(totalNet), 4, RoundingMode.HALF_UP)));
        summary.put("expenseBreakup", expenseBreakup);
        summary.put("listingsUnmapped", listings.stream().filter(l -> "UNMAPPED".equals(l.mappingSource())).count());
        summary.put("listingsNeedingAttention", attention.size());
        summary.put("complete", attention.stream().noneMatch(m -> ((List<?>) m.get("issues")).stream()
                .anyMatch(i -> i.toString().startsWith("Not mapped") || i.toString().startsWith("No cost"))));

        List<Map<String, Object>> uploads = new ArrayList<>();
        for (PnlUpload u : uploadRepo.findByAccountIdAndMonthOrderByChannelAscReportTypeAsc(currentAccount.id(), month)) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("channel", u.getChannel());
            m.put("reportType", u.getReportType());
            m.put("fileName", u.getFileName());
            m.put("rows", u.getRowCount());
            m.put("uploadedAt", u.getUploadedAt());
            uploads.add(m);
        }
        Map<String, Object> settings = new LinkedHashMap<>();
        settings.put("includeTaxCredits", includeTaxCredits);
        settings.put("deductOutputGst", deductOutputGst);
        settings.put("adsGstRate", adsGstRate);
        settings.put("returnLossPercent", returnLossPercent);
        if (adsNote != null) settings.put("flipkartAds", adsNote);
        settings.put("fixedExpenseSplit", "by net units across all channels");

        return new Report(month, summary, byChannel, listings, productList, attention, uploads, settings);
    }

    // ------------------------------------------------------------------ GST columns

    /**
     * Stores the sale GST % and the GST amount on every pnl_channel_line row, so the table can be read on its
     * own. gst_rate comes from the mapped product's cost row; gst_amount = sales x rate / (100 + rate).
     * Call it after uploads, mapping changes and cost changes. Pass null to refresh every month.
     *
     * @return number of rows written
     */
    @Transactional
    public int refreshGst(String monthOrNull) {
        List<String> months = monthOrNull == null || monthOrNull.isBlank()
                ? lineRepo.distinctMonths(currentAccount.id()) : List.of(YearMonth.parse(monthOrNull.trim()).toString());
        int written = 0;
        for (String month : months) {
            Map<String, BigDecimal> rates = new LinkedHashMap<>();
            for (ListingPnl l : build(month).listings()) {
                rates.put(l.channel() + "|" + l.channelSku(), l.gstRate() == null ? BigDecimal.ZERO : l.gstRate());
            }
            for (PnlChannelLine line : lineRepo.findByAccountIdAndMonth(currentAccount.id(), month)) {
                BigDecimal rate = rates.getOrDefault(line.getChannel() + "|" + line.getChannelSku(), BigDecimal.ZERO);
                BigDecimal amount = rate.signum() > 0
                        ? line.getSalesAmount().multiply(rate).divide(HUNDRED.add(rate), 4, RoundingMode.HALF_UP)
                        : BigDecimal.ZERO.setScale(4);
                line.setGstRate(rate.setScale(2, RoundingMode.HALF_UP));
                line.setGstAmount(amount);
                lineRepo.save(line);
                written++;
            }
        }
        return written;
    }

    // ------------------------------------------------------------------ Excel

    public byte[] excel(String month) throws IOException {
        Report r = build(month);
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle bold = wb.createCellStyle();
            Font f = wb.createFont();
            f.setBold(true);
            bold.setFont(f);

            Sheet s = wb.createSheet("Summary");
            int i = 0;
            row(s, i++, bold, "Profit & Loss", r.month());
            i++;
            for (Map.Entry<String, Object> e : r.summary().entrySet()) {
                if (e.getValue() instanceof Map<?, ?>) continue;
                row(s, i++, null, label(e.getKey()), e.getValue());
            }
            i++;
            row(s, i++, bold, "Expenses entered");
            Object br = r.summary().get("expenseBreakup");
            if (br instanceof Map<?, ?> m) for (Map.Entry<?, ?> e : m.entrySet()) row(s, i++, null, e.getKey().toString(), e.getValue());
            i++;
            row(s, i++, bold, "By channel");
            for (Map.Entry<String, Map<String, Object>> ch : r.byChannel().entrySet()) {
                row(s, i++, bold, ch.getKey());
                for (Map.Entry<String, Object> e : ch.getValue().entrySet()) row(s, i++, null, "  " + label(e.getKey()), e.getValue());
            }
            i++;
            row(s, i++, bold, "Settings");
            for (Map.Entry<String, Object> e : r.settings().entrySet()) row(s, i++, null, label(e.getKey()), e.getValue());
            s.setColumnWidth(0, 34 * 256);
            s.setColumnWidth(1, 18 * 256);

            Sheet ls = wb.createSheet("By listing");
            row(ls, 0, bold, "Channel", "Channel SKU", "Title", "Mapped to", "Mapping", "Dispatched", "RTO",
                    "Customer returns", "Cancelled", "Net sold", "Sales", "Settlement", "Tax credits", "Ads",
                    "GST %", "Output GST", "Product cost", "Return loss", "Per-unit exp.", "Fixed exp. share", "Profit",
                    "Profit / unit", "Margin %", "Issues");
            int j = 1;
            for (ListingPnl l : r.listings()) {
                row(ls, j++, null, l.channel(), l.channelSku(), l.title(), l.mappedTo(), l.mappingSource(),
                        l.dispatchedUnits(), l.rtoUnits(), l.customerReturnUnits(), l.cancelledUnits(), l.netUnits(),
                        l.salesAmount(), l.settlement(), l.taxCredits(), l.ads(), l.gstRate(), l.outputGst(), l.productCost(),
                        l.returnLoss(), l.perUnitExpenses(), l.fixedExpenseShare(), l.profit(), l.profitPerUnit(),
                        l.marginPercent(), String.join("; ", l.issues()));
            }
            ls.createFreezePane(2, 1);

            Sheet ps = wb.createSheet("By product");
            row(ps, 0, bold, "EarendelKids SKU", "Name", "Units sold", "Cost price", "Settlement", "Ads",
                    "Output GST", "Product cost", "Other expenses", "Profit", "Profit / unit");
            j = 1;
            for (ProductPnl p : r.products()) {
                row(ps, j++, null, p.itemSku(), p.itemName(), p.unitsSold(), p.costPrice(), p.settlement(), p.ads(),
                        p.outputGst(), p.productCost(), p.expenses(), p.profit(), p.profitPerUnit());
            }
            ps.createFreezePane(1, 1);

            Sheet ns = wb.createSheet("Needs attention");
            row(ns, 0, bold, "Channel", "Channel SKU", "Net units", "Profit", "Issues");
            j = 1;
            for (Map<String, Object> m : r.needsAttention()) {
                row(ns, j++, null, m.get("channel"), m.get("channelSku"), m.get("netUnits"), m.get("profit"),
                        String.join("; ", ((List<?>) m.get("issues")).stream().map(Object::toString).toList()));
            }

            wb.write(out);
            return out.toByteArray();
        }
    }

    // ------------------------------------------------------------------ helpers

    private static Map<String, BigDecimal> money(ListingPnl l) {
        Map<String, BigDecimal> m = new LinkedHashMap<>();
        m.put("salesAmount", l.salesAmount());
        m.put("settlement", l.settlement());
        m.put("ads", l.ads());
        m.put("outputGst", l.outputGst());
        m.put("productCost", l.productCost());
        m.put("returnLoss", l.returnLoss());
        m.put("perUnitExpenses", l.perUnitExpenses());
        m.put("fixedExpenseShare", l.fixedExpenseShare());
        m.put("profit", l.profit());
        return m;
    }

    private static void add(Map<String, Object> m, String k, int v) {
        m.merge(k, v, (x, y) -> (Integer) x + (Integer) y);
    }

    private static BigDecimal r2(BigDecimal v) {
        return v == null ? null : v.setScale(2, RoundingMode.HALF_UP);
    }

    private static String label(String key) {
        return key.replaceAll("([A-Z])", " $1").toLowerCase();
    }

    private static void row(Sheet s, int idx, CellStyle style, Object... values) {
        Row row = s.createRow(idx);
        for (int c = 0; c < values.length; c++) {
            Object v = values[c];
            var cell = row.createCell(c);
            if (v instanceof Number n) cell.setCellValue(n.doubleValue());
            else if (v != null) cell.setCellValue(v.toString());
            if (style != null) cell.setCellStyle(style);
        }
    }

    /**
     * Flipkart's P&L report states what it really deducted for ads in the month. That is the cash taken from
     * the payout, so it replaces the ads-report total. The ads report (if uploaded) only decides how the
     * total is shared across listings; without it the total is shared by sales. Returns a note for the
     * report settings, or null when the P&L report carries no ad total.
     */
    private Map<String, Object> applyFlipkartSummaryAds(Map<String, Agg> agg, String month) {
        BigDecimal reportAds = uploadRepo
                .findByAccountIdAndChannelAndReportTypeAndMonth(currentAccount.id(), PnlUploadService.FLIPKART, PnlUploadService.SALES, month)
                .map(PnlUpload::getSummaryAds).orElse(null);
        if (reportAds == null) return null;
        List<Agg> fk = agg.values().stream().filter(a -> PnlUploadService.FLIPKART.equals(a.channel)).toList();
        BigDecimal csvTotal = fk.stream().map(a -> a.adsExGst).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal salesTotal = fk.stream().map(a -> a.sales.max(BigDecimal.ZERO)).reduce(BigDecimal.ZERO, BigDecimal::add);
        String share;
        if (csvTotal.signum() > 0) {
            share = "ads report";
            for (Agg a : fk) a.adsExGst = a.adsExGst.multiply(reportAds).divide(csvTotal, 6, RoundingMode.HALF_UP);
        } else if (salesTotal.signum() > 0) {
            share = "sales";
            for (Agg a : fk) a.adsExGst = reportAds.multiply(a.sales.max(BigDecimal.ZERO)).divide(salesTotal, 6, RoundingMode.HALF_UP);
        } else {
            return null;
        }
        Map<String, Object> note = new LinkedHashMap<>();
        note.put("source", "Flipkart P&L report (Overall Summary)");
        note.put("amount", r2(reportAds));
        note.put("adsReportTotal", csvTotal.signum() > 0 ? r2(csvTotal) : null);
        note.put("sharedBy", share);
        return note;
    }

    /**
     * Flipkart's SKU sheet only carries part of the GST/TCS/TDS it withholds; the Overall Summary carries all of it
     * (Input Tax Credits). The rest is withheld from the payout and claimed back as credit, but the file does not say
     * which SKU it belongs to. It is kept at channel level, not shared across listings, so every listing's fees and
     * settlement match the file; the channel's fees and tax credits both include it. Profit does not move.
     */
    private BigDecimal flipkartCreditsNotBySku(Map<String, Agg> agg, String month) {
        BigDecimal reportCredits = uploadRepo
                .findByAccountIdAndChannelAndReportTypeAndMonth(currentAccount.id(), PnlUploadService.FLIPKART, PnlUploadService.SALES, month)
                .map(PnlUpload::getSummaryCredits).orElse(null);
        if (reportCredits == null) return BigDecimal.ZERO;
        BigDecimal inSkuSheet = agg.values().stream().filter(a -> PnlUploadService.FLIPKART.equals(a.channel))
                .map(a -> a.taxCredits).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal extra = reportCredits.subtract(inSkuSheet);
        return extra.signum() > 0 ? r2(extra) : BigDecimal.ZERO;
    }

    /** Per channel SKU totals across the month's report types. */
    private static final class Agg {
        final String channel;
        final String sku;
        String title;
        int dispatched, rto, rvp, cancelled, net;
        BigDecimal sales = BigDecimal.ZERO, settlement = BigDecimal.ZERO, taxCredits = BigDecimal.ZERO;
        BigDecimal adsInclGst = BigDecimal.ZERO, adsExGst = BigDecimal.ZERO;

        Agg(String channel, String sku) {
            this.channel = channel;
            this.sku = sku;
        }

        void add(PnlChannelLine l) {
            if (title == null && l.getTitle() != null) title = l.getTitle();
            dispatched += l.getDispatchedUnits();
            rto += l.getRtoUnits();
            rvp += l.getCustomerReturnUnits();
            cancelled += l.getCancelledUnits();
            net += l.getNetUnits();
            sales = sales.add(l.getSalesAmount());
            settlement = settlement.add(l.getSettlementAmount());
            taxCredits = taxCredits.add(l.getTaxCredits());
            if (l.isAdsIncludesGst()) adsInclGst = adsInclGst.add(l.getAdsAmount());
            else adsExGst = adsExGst.add(l.getAdsAmount());
        }
    }

    /** Per EarendelKids SKU totals. */
    private static final class ProductAcc {
        final String sku;
        final ItemCost cost;
        BigDecimal units = BigDecimal.ZERO, settlement = BigDecimal.ZERO, ads = BigDecimal.ZERO,
                outputGst = BigDecimal.ZERO, productCost = BigDecimal.ZERO, expenses = BigDecimal.ZERO,
                profit = BigDecimal.ZERO;

        ProductAcc(String sku, ItemCost cost) {
            this.sku = sku;
            this.cost = cost;
        }

        ProductPnl toPnl() {
            return new ProductPnl(sku, cost == null ? null : cost.getItemName(), units.stripTrailingZeros(),
                    cost == null ? null : cost.getCostPrice(), r2(settlement), r2(ads), r2(outputGst),
                    r2(productCost), r2(expenses), r2(profit),
                    units.signum() > 0 ? r2(profit.divide(units, 4, RoundingMode.HALF_UP)) : null);
        }
    }
}
