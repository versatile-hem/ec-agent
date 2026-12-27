package com.ek.app.pnl.service;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.ek.app.account.CurrentAccount;
import com.ek.app.pnl.db.PnlChannelLine;
import com.ek.app.pnl.db.PnlChannelLineRepository;
import com.ek.app.pnl.db.PnlUpload;
import com.ek.app.pnl.db.PnlUploadRepository;
import com.ek.app.pnl.parse.FlipkartAdsParser;
import com.ek.app.pnl.parse.FlipkartPnlParser;
import com.ek.app.pnl.parse.MeeshoCatalogParser;
import com.ek.app.pnl.parse.ParseResult;
import com.ek.app.pnl.parse.ParsedLine;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/** Reads a monthly channel report and stores it. Re-uploading the same channel/type/month replaces it. */
@Service
@RequiredArgsConstructor
@Slf4j
public class PnlUploadService {

    public static final String FLIPKART = "FLIPKART";
    public static final String MEESHO = "MEESHO";
    public static final String SALES = "SALES";
    public static final String ADS = "ADS";
    public static final String CATALOG_PROFIT = "CATALOG_PROFIT";

    private static final Pattern FILE_PERIOD = Pattern.compile("(\\d{4}-\\d{2}-\\d{2})_(\\d{4}-\\d{2}-\\d{2})");

    private final FlipkartPnlParser flipkartPnlParser;
    private final FlipkartAdsParser flipkartAdsParser;
    private final MeeshoCatalogParser meeshoParser;
    private final PnlUploadRepository uploadRepo;
    private final PnlChannelLineRepository lineRepo;
    private final CurrentAccount currentAccount;

    @Transactional
    public Map<String, Object> upload(String channelIn, String typeIn, String monthIn, String fileName,
            InputStream content, boolean force) throws IOException {
        String channel = channelIn.trim().toUpperCase(Locale.ROOT);
        String type = typeIn.trim().toUpperCase(Locale.ROOT);
        String month = YearMonth.parse(monthIn.trim()).toString();

        Long accountId = currentAccount.id();
        ParseResult parsed = switch (channel + "/" + type) {
            case FLIPKART + "/" + SALES -> flipkartPnlParser.parse(content);
            case FLIPKART + "/" + ADS -> flipkartAdsParser.parse(content);
            case MEESHO + "/" + CATALOG_PROFIT -> meeshoParser.parse(content);
            default -> throw new IllegalArgumentException(
                    "Unsupported report: " + channel + "/" + type + ". Supported: FLIPKART/SALES, FLIPKART/ADS, MEESHO/CATALOG_PROFIT");
        };

        String period = parsed.detectedPeriod();
        if (period == null && fileName != null) {
            Matcher m = FILE_PERIOD.matcher(fileName);
            if (m.find()) period = m.group(1) + " to " + m.group(2);
        }
        if (period != null && !period.startsWith(month + "-01") && !force) {
            throw new IllegalArgumentException("The file covers '" + period + "' but month=" + month
                    + " was given. Check the file, or add force=true to store it anyway.");
        }

        PnlUpload upload = uploadRepo.findByAccountIdAndChannelAndReportTypeAndMonth(accountId, channel, type, month).orElseGet(PnlUpload::new);
        boolean replaced = upload.getId() != null;
        if (replaced) {
            lineRepo.deleteByUploadId(accountId, upload.getId());
        }
        upload.setAccountId(accountId);
        upload.setChannel(channel);
        upload.setReportType(type);
        upload.setMonth(month);
        upload.setFileName(fileName);
        upload.setDetectedPeriod(period);
        upload.setSummaryAds(parsed.summaryAds());
        upload.setSummaryCredits(parsed.summaryCredits());
        upload.setRowCount(parsed.lines().size());
        upload.setUploadedAt(Instant.now());
        upload = uploadRepo.save(upload);

        BigDecimal settlement = BigDecimal.ZERO;
        BigDecimal ads = BigDecimal.ZERO;
        int net = 0;
        for (ParsedLine p : parsed.lines()) {
            PnlChannelLine l = new PnlChannelLine();
            l.setAccountId(accountId);
            l.setUploadId(upload.getId());
            l.setMonth(month);
            l.setChannel(channel);
            l.setReportType(type);
            l.setChannelSku(p.channelSku());
            String title = p.title() == null ? null : p.title().replaceAll("\\s+", " ").trim();
            l.setTitle(title == null ? null : title.substring(0, Math.min(500, title.length())));
            l.setGrossUnits(p.grossUnits());
            l.setCancelledUnits(p.cancelledUnits());
            l.setRtoUnits(p.rtoUnits());
            l.setCustomerReturnUnits(p.customerReturnUnits());
            l.setDispatchedUnits(p.dispatchedUnits());
            l.setNetUnits(p.netUnits());
            l.setSalesAmount(p.salesAmount());
            l.setMarketplaceFees(p.marketplaceFees());
            l.setSettlementAmount(p.settlementAmount());
            l.setTaxCredits(p.taxCredits());
            l.setPendingAmount(p.pendingAmount());
            l.setAdsAmount(p.adsAmount());
            l.setAdsIncludesGst(p.adsIncludesGst());
            lineRepo.save(l);
            settlement = settlement.add(p.settlementAmount());
            ads = ads.add(p.adsAmount());
            net += p.netUnits();
        }
        log.info("Stored {} {} {} with {} rows (replaced={})", channel, type, month, parsed.lines().size(), replaced);

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("uploadId", upload.getId());
        out.put("channel", channel);
        out.put("reportType", type);
        out.put("month", month);
        out.put("detectedPeriod", period);
        out.put("rows", parsed.lines().size());
        out.put("replacedPreviousUpload", replaced);
        out.put("totalNetUnits", net);
        out.put("totalSettlement", settlement);
        out.put("totalAds", ads);
        if (parsed.summaryAds() != null) out.put("summaryAds", parsed.summaryAds());
        out.put("warnings", parsed.warnings());
        return out;
    }
}
