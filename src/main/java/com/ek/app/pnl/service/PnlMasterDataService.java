package com.ek.app.pnl.service;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.ek.app.pnl.db.ChannelSkuMap;
import com.ek.app.pnl.db.ChannelSkuMapRepository;
import com.ek.app.pnl.db.ItemCost;
import com.ek.app.pnl.db.ItemCostRepository;
import com.ek.app.pnl.db.PnlChannelLine;
import com.ek.app.pnl.db.PnlChannelLineRepository;
import com.ek.app.pnl.db.PnlExpense;
import com.ek.app.pnl.db.PnlExpenseRepository;
import com.ek.app.pnl.parse.Num;
import com.ek.app.pnl.parse.SimpleCsv;

import lombok.RequiredArgsConstructor;

/** SKU mapping, cost prices and expenses: the data the P&L needs besides the channel reports. */
@Service
@RequiredArgsConstructor
public class PnlMasterDataService {

    /** Cost rows without a date apply from the beginning. */
    public static final LocalDate ALWAYS = LocalDate.of(2000, 1, 1);

    private final ChannelSkuMapRepository mapRepo;
    private final ItemCostRepository costRepo;
    private final PnlExpenseRepository expenseRepo;
    private final com.ek.app.pnl.db.PnlUploadRepository uploadRepo;
    private final PnlChannelLineRepository lineRepo;
    private final com.ek.app.account.CurrentAccount currentAccount;

    public record MappingItem(String itemSku, BigDecimal qty) {
    }

    // ------------------------------------------------------------------ SKU mapping

    public List<ChannelSkuMap> mappings(String channel) {
        Long accountId = currentAccount.id();
        return channel == null || channel.isBlank() ? mapRepo.findByAccountId(accountId)
                : mapRepo.findByAccountIdAndChannelOrderByChannelSkuAsc(accountId, channel.trim().toUpperCase(Locale.ROOT));
    }

    /** Replaces everything mapped to one channel SKU (one item = single/pack, several = combo). */
    @Transactional
    public List<ChannelSkuMap> setMapping(String channel, String channelSku, List<MappingItem> items) {
        String ch = channel.trim().toUpperCase(Locale.ROOT);
        String cs = channelSku.trim();
        if (cs.isEmpty()) throw new IllegalArgumentException("channel_sku is required");
        Long accountId = currentAccount.id();
        mapRepo.deleteMapping(accountId, ch, cs);
        mapRepo.flush();
        List<ChannelSkuMap> saved = new ArrayList<>();
        for (MappingItem it : items) {
            if (it.itemSku() == null || it.itemSku().isBlank()) continue;
            BigDecimal qty = it.qty() == null ? BigDecimal.ONE : it.qty();
            if (qty.signum() <= 0) throw new IllegalArgumentException("qty must be more than 0 for " + it.itemSku());
            ChannelSkuMap m = new ChannelSkuMap();
            m.setAccountId(accountId);
            m.setChannel(ch);
            m.setChannelSku(cs);
            m.setItemSku(it.itemSku().trim());
            m.setQty(qty);
            saved.add(mapRepo.save(m));
        }
        return saved;
    }

    /**
     * CSV columns: channel, channel_sku, item_sku, qty (other columns such as title are ignored).
     * Several rows with the same channel + channel_sku = a combo. Rows with an empty item_sku are skipped.
     */
    @Transactional
    public Map<String, Object> importMappings(InputStream csv) throws IOException {
        List<List<String>> rows = SimpleCsv.read(csv);
        if (rows.isEmpty()) throw new IllegalArgumentException("Empty file");
        Map<String, Integer> h = header(rows.get(0));
        int cCh = need(h, "channel"), cCs = need(h, "channel_sku"), cItem = need(h, "item_sku");
        Integer cQty = h.get("qty");

        Map<String, List<MappingItem>> grouped = new LinkedHashMap<>();
        int skipped = 0;
        for (int i = 1; i < rows.size(); i++) {
            List<String> r = rows.get(i);
            String item = get(r, cItem);
            if (item.isBlank()) {
                skipped++;
                continue;
            }
            String key = get(r, cCh).toUpperCase(Locale.ROOT) + "\u0000" + get(r, cCs);
            BigDecimal qty = cQty == null || get(r, cQty).isBlank() ? BigDecimal.ONE : Num.dec(get(r, cQty));
            grouped.computeIfAbsent(key, k -> new ArrayList<>()).add(new MappingItem(item, qty));
        }
        grouped.forEach((key, items) -> {
            String[] p = key.split("\u0000", 2);
            setMapping(p[0], p[1], items);
        });
        return Map.of("channelSkusMapped", grouped.size(), "rowsSkippedWithoutItemSku", skipped);
    }

    /**
     * CSV to fill in: every channel SKU seen in uploaded reports, with the current mapping
     * (or a suggestion when the channel SKU equals a known EarendelKids SKU).
     */
    public String mappingTemplateCsv(String month, boolean onlyUnmapped) {
        Long accountId = currentAccount.id();
        Map<String, List<ChannelSkuMap>> existing = mapRepo.findByAccountId(accountId).stream()
                .collect(Collectors.groupingBy(m -> m.getChannel() + "\u0000" + m.getChannelSku()));
        java.util.Set<String> knownItems = costRepo.findByAccountIdOrderByItemSkuAscEffectiveFromDesc(accountId).stream().map(ItemCost::getItemSku)
                .collect(Collectors.toSet());

        Map<String, String[]> skus = new LinkedHashMap<>(); // key -> {channel, sku, title, netUnits}
        List<PnlChannelLine> lines = month == null || month.isBlank() ? lineRepo.findByAccountId(accountId) : lineRepo.findByAccountIdAndMonth(accountId, month);
        for (PnlChannelLine l : lines) {
            String key = l.getChannel() + "\u0000" + l.getChannelSku();
            String[] v = skus.computeIfAbsent(key, k -> new String[] { l.getChannel(), l.getChannelSku(), "", "0" });
            if (l.getTitle() != null && v[2].isEmpty()) v[2] = l.getTitle();
            v[3] = String.valueOf(Integer.parseInt(v[3]) + l.getNetUnits());
        }

        StringBuilder sb = new StringBuilder("channel,channel_sku,title,net_units,item_sku,qty\n");
        for (Map.Entry<String, String[]> e : skus.entrySet()) {
            String[] v = e.getValue();
            List<ChannelSkuMap> mapped = existing.get(e.getKey());
            if (mapped != null && !mapped.isEmpty()) {
                if (onlyUnmapped) continue;
                for (ChannelSkuMap m : mapped) {
                    sb.append(csv(v[0])).append(',').append(csv(v[1])).append(',').append(csv(v[2])).append(',')
                            .append(v[3]).append(',').append(csv(m.getItemSku())).append(',')
                            .append(m.getQty().stripTrailingZeros().toPlainString()).append('\n');
                }
            } else {
                String suggestion = knownItems.contains(v[1]) ? v[1] : "";
                sb.append(csv(v[0])).append(',').append(csv(v[1])).append(',').append(csv(v[2])).append(',')
                        .append(v[3]).append(',').append(csv(suggestion)).append(',').append("1").append('\n');
            }
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ cost prices

    public List<ItemCost> costs() {
        return costRepo.findByAccountIdOrderByItemSkuAscEffectiveFromDesc(currentAccount.id());
    }

    /** Saves a cost given as one final number. Any stored breakdown no longer matches it, so the breakdown is cleared. */
    @Transactional
    public ItemCost setCost(String itemSku, String itemName, BigDecimal costPrice, BigDecimal saleGstRate,
            LocalDate effectiveFrom) {
        return setCost(itemSku, itemName, costPrice, null, null, null, saleGstRate, effectiveFrom);
    }

    /**
     * Saves a cost. With purchasePrice given, the cost per unit is worked out here as
     * purchasePrice + purchaseGst (what you cannot claim, default 0) + packingCost, and costPrice is ignored,
     * so the parts and the total can never disagree. Without it, costPrice is required and the breakdown is cleared.
     */
    @Transactional
    public ItemCost setCost(String itemSku, String itemName, BigDecimal costPrice, BigDecimal purchasePrice,
            BigDecimal purchaseGst, BigDecimal packingCost, BigDecimal saleGstRate, LocalDate effectiveFrom) {
        if (itemSku == null || itemSku.isBlank()) throw new IllegalArgumentException("item_sku is required");
        for (BigDecimal part : new BigDecimal[] { purchasePrice, purchaseGst, packingCost }) {
            if (part != null && part.signum() < 0) throw new IllegalArgumentException("Prices and packing must be 0 or more for " + itemSku);
        }
        BigDecimal total;
        if (purchasePrice != null) {
            BigDecimal gst = purchaseGst == null ? BigDecimal.ZERO : purchaseGst;
            BigDecimal pack = packingCost == null ? BigDecimal.ZERO : packingCost;
            total = purchasePrice.add(gst).add(pack).setScale(2, java.math.RoundingMode.HALF_UP);
        } else {
            if (costPrice == null || costPrice.signum() < 0) throw new IllegalArgumentException("cost_price must be 0 or more for " + itemSku);
            total = costPrice;
        }
        LocalDate from = effectiveFrom == null ? ALWAYS : effectiveFrom;
        Long accountId = currentAccount.id();
        ItemCost c = costRepo.findByAccountIdAndItemSkuAndEffectiveFrom(accountId, itemSku.trim(), from).orElseGet(ItemCost::new);
        c.setAccountId(accountId);
        c.setItemSku(itemSku.trim());
        if (itemName != null && !itemName.isBlank()) c.setItemName(itemName.trim());
        c.setCostPrice(total);
        if (purchasePrice != null) {
            c.setPurchasePrice(purchasePrice.setScale(2, java.math.RoundingMode.HALF_UP));
            c.setPurchaseGst((purchaseGst == null ? BigDecimal.ZERO : purchaseGst).setScale(2, java.math.RoundingMode.HALF_UP));
            c.setPackingCost((packingCost == null ? BigDecimal.ZERO : packingCost).setScale(2, java.math.RoundingMode.HALF_UP));
        } else {
            c.setPurchasePrice(null);
            c.setPurchaseGst(null);
            c.setPackingCost(null);
        }
        c.setSaleGstRate(saleGstRate);
        c.setEffectiveFrom(from);
        return costRepo.save(c);
    }

    /**
     * Removes a product and its whole cost history. Marketplace listings still linked to it would silently lose
     * their product cost, so unless force is set the call is refused while any listing uses it. With force the
     * links to this product are removed too (a listing that sells other products keeps those).
     */
    @Transactional
    public Map<String, Object> deleteProduct(String itemSku, boolean force) {
        if (itemSku == null || itemSku.isBlank()) throw new IllegalArgumentException("item_sku is required");
        String sku = itemSku.trim();
        Long accountId = currentAccount.id();
        boolean exists = costRepo.findByAccountIdOrderByItemSkuAscEffectiveFromDesc(accountId).stream()
                .anyMatch(c -> sku.equals(c.getItemSku()));
        if (!exists) throw new IllegalArgumentException("Product not found: " + sku);
        List<ChannelSkuMap> links = mapRepo.findByAccountIdAndItemSku(accountId, sku);
        if (!links.isEmpty() && !force) {
            String where = links.stream().limit(5).map(m -> m.getChannel() + " " + m.getChannelSku())
                    .collect(java.util.stream.Collectors.joining(", "));
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.CONFLICT,
                    sku + " is linked to " + links.size() + " marketplace listing" + (links.size() == 1 ? "" : "s")
                            + " (" + where + (links.size() > 5 ? ", ..." : "") + "). Deleting it unlinks them.");
        }
        int removedLinks = links.isEmpty() ? 0 : mapRepo.deleteByItem(accountId, sku);
        int removedCosts = costRepo.deleteProduct(accountId, sku);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("itemSku", sku);
        out.put("costRowsDeleted", removedCosts);
        out.put("listingsUnlinked", removedLinks);
        return out;
    }

    /**
     * CSV columns: item_sku, item_name (optional), then either cost_price (one final number) or purchase_price
     * with optional purchase_gst and packing_cost (the cost is their sum), sale_gst_rate, effective_from (yyyy-MM-dd, optional).
     */
    @Transactional
    public Map<String, Object> importCosts(InputStream csv) throws IOException {
        List<List<String>> rows = SimpleCsv.read(csv);
        if (rows.isEmpty()) throw new IllegalArgumentException("Empty file");
        Map<String, Integer> h = header(rows.get(0));
        int cSku = need(h, "item_sku");
        Integer cCost = h.get("cost_price"), cBuy = h.get("purchase_price"), cBuyGst = h.get("purchase_gst"), cPack = h.get("packing_cost");
        if (cCost == null && cBuy == null) throw new IllegalArgumentException("The file needs a purchase_price column (or cost_price)");
        Integer cName = h.get("item_name"), cGst = h.get("sale_gst_rate"), cFrom = h.get("effective_from");
        int saved = 0, skipped = 0;
        for (int i = 1; i < rows.size(); i++) {
            List<String> r = rows.get(i);
            String buy = cBuy == null ? "" : get(r, cBuy);
            String total = cCost == null ? "" : get(r, cCost);
            if (get(r, cSku).isBlank() || (buy.isBlank() && total.isBlank())) {
                skipped++;
                continue;
            }
            String from = cFrom == null ? "" : get(r, cFrom);
            BigDecimal gstRate = cGst == null || get(r, cGst).isBlank() ? null : Num.dec(get(r, cGst));
            String name = cName == null ? null : get(r, cName);
            LocalDate date = from.isBlank() ? null : LocalDate.parse(from);
            if (!buy.isBlank()) {
                String gst = cBuyGst == null ? "" : get(r, cBuyGst);
                String pack = cPack == null ? "" : get(r, cPack);
                setCost(get(r, cSku), name, null, Num.dec(buy), gst.isBlank() ? null : Num.dec(gst),
                        pack.isBlank() ? null : Num.dec(pack), gstRate, date);
            } else {
                setCost(get(r, cSku), name, Num.dec(total), gstRate, date);
            }
            saved++;
        }
        return Map.of("costsSaved", saved, "rowsSkipped", skipped);
    }

    /** Cost valid for a month: latest effective_from on or before the month's last day. */
    public Map<String, ItemCost> costsForMonth(YearMonth month) {
        LocalDate end = month.atEndOfMonth();
        Map<String, ItemCost> out = new HashMap<>();
        for (ItemCost c : costRepo.findByAccountIdOrderByItemSkuAscEffectiveFromDesc(currentAccount.id())) {
            if (c.getEffectiveFrom().isAfter(end)) continue;
            ItemCost cur = out.get(c.getItemSku());
            if (cur == null || c.getEffectiveFrom().isAfter(cur.getEffectiveFrom())) out.put(c.getItemSku(), c);
        }
        return out;
    }

    // ------------------------------------------------------------------ expenses

    public List<PnlExpense> expenses(String month) {
        return expenseRepo.findByAccountIdAndMonthOrderByKindAscCategoryAsc(currentAccount.id(), YearMonth.parse(month).toString());
    }

    @Transactional
    public PnlExpense addExpense(String month, PnlExpense.Kind kind, String category, BigDecimal amount, String note) {
        if (kind == null) throw new IllegalArgumentException("kind must be PER_UNIT or FIXED_MONTHLY");
        if (category == null || category.isBlank()) throw new IllegalArgumentException("category is required");
        if (amount == null || amount.signum() < 0) throw new IllegalArgumentException("amount must be 0 or more");
        PnlExpense e = new PnlExpense();
        e.setAccountId(currentAccount.id());
        e.setMonth(YearMonth.parse(month).toString());
        e.setKind(kind);
        e.setCategory(category.trim());
        e.setAmount(amount);
        e.setNote(note);
        return expenseRepo.save(e);
    }

    /** Changes one expense of the signed-in account (month stays the same). */
    @Transactional
    public PnlExpense updateExpense(Long id, PnlExpense.Kind kind, String category, BigDecimal amount, String note) {
        PnlExpense e = expenseRepo.findByIdAndAccountId(id, currentAccount.id())
                .orElseThrow(() -> new IllegalArgumentException("Expense not found"));
        if (kind == null) throw new IllegalArgumentException("kind must be PER_UNIT or FIXED_MONTHLY");
        if (category == null || category.isBlank()) throw new IllegalArgumentException("category is required");
        if (amount == null || amount.signum() < 0) throw new IllegalArgumentException("amount must be 0 or more");
        e.setKind(kind);
        e.setCategory(category.trim());
        e.setAmount(amount);
        e.setNote(note);
        return expenseRepo.save(e);
    }

    /** Months with at least one uploaded report, newest first. */
    public List<String> months() {
        return uploadRepo.findMonths(currentAccount.id());
    }

    @Transactional
    public void deleteExpense(Long id) {
        expenseRepo.delete(expenseRepo.findByIdAndAccountId(id, currentAccount.id())
                .orElseThrow(() -> new IllegalArgumentException("Expense not found")));
    }

    /** Copies last month's FIXED_MONTHLY and PER_UNIT expenses into a month that has none yet. */
    @Transactional
    public List<PnlExpense> copyExpenses(String fromMonth, String toMonth) {
        String to = YearMonth.parse(toMonth).toString();
        if (!expenseRepo.findByAccountIdAndMonthOrderByKindAscCategoryAsc(currentAccount.id(), to).isEmpty()) {
            throw new IllegalArgumentException(to + " already has expenses");
        }
        List<PnlExpense> out = new ArrayList<>();
        for (PnlExpense e : expenses(fromMonth)) {
            out.add(addExpense(to, e.getKind(), e.getCategory(), e.getAmount(), e.getNote()));
        }
        return out;
    }

    // ------------------------------------------------------------------ helpers

    private static Map<String, Integer> header(List<String> row) {
        Map<String, Integer> h = new HashMap<>();
        for (int i = 0; i < row.size(); i++) h.putIfAbsent(row.get(i).trim().toLowerCase(Locale.ROOT), i);
        return h;
    }

    private static int need(Map<String, Integer> h, String name) {
        Integer i = h.get(name);
        if (i == null) throw new IllegalArgumentException("Column '" + name + "' is missing");
        return i;
    }

    private static String get(List<String> r, int i) {
        return i < r.size() && r.get(i) != null ? r.get(i).trim() : "";
    }

    static String csv(String s) {
        if (s == null) return "";
        return s.contains(",") || s.contains("\"") || s.contains("\n") ? "\"" + s.replace("\"", "\"\"") + "\"" : s;
    }
}
