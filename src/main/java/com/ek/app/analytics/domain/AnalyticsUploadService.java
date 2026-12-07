package com.ek.app.analytics.domain;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.ek.app.analytics.app.dto.ChannelMetricsDTO;
import com.ek.app.analytics.app.dto.KPIsDTO;
import com.ek.app.analytics.app.dto.ProductAnalyticsRecordDTO;
import com.ek.app.analytics.app.dto.ReportSummaryDTO;
import com.ek.app.analytics.app.dto.UploadResponseDTO;
import com.ek.app.analytics.app.dto.ValidationStatsDTO;
import com.ek.app.analytics.app.exception.FileParseException;
import com.ek.app.analytics.app.exception.FileUploadException;
import com.ek.app.analytics.infra.db.AnalyticsReport;
import com.ek.app.analytics.infra.db.AnalyticsReport.ReportStatus;
import com.ek.app.analytics.infra.db.AnalyticsReportRepository;
import com.ek.app.analytics.infra.db.ProductAnalyticsRecord;
import com.ek.app.analytics.infra.db.ProductAnalyticsRecord.Marketplace;
import com.ek.app.analytics.infra.db.ProductAnalyticsRecord.RecordStatus;
import com.ek.app.analytics.infra.db.ProductAnalyticsRecordRepository;
import com.ek.app.productcatalog.infra.db.ProductRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * Service for handling analytics file uploads, parsing, enrichment and storage
 * Features:
 * - Parse Excel/CSV files with analytics data
 * - Enrich with product pricing from ProductRepository
 * - Calculate margins and KPIs
 * - Batch insert records to database
 */
@Service
@Slf4j
@RequiredArgsConstructor
public class AnalyticsUploadService {
    
    private final AnalyticsFileParser fileParser;
    private final AnalyticsReportRepository analyticsReportRepository;
    private final ProductAnalyticsRecordRepository productAnalyticsRecordRepository;
    private final ProductRepository productRepository;
    private final ObjectMapper objectMapper;
    
    private static final int BATCH_SIZE = 1000;
    
    @Transactional
    public UploadResponseDTO uploadAndProcess(MultipartFile file, String uploadedBy) {
        try {
            // Create report record
            AnalyticsReport report = new AnalyticsReport();
            report.setFileName(file.getOriginalFilename());
            report.setUploadedBy(uploadedBy);
            report.setStatus(ReportStatus.PROCESSING);
            report.setUploadedAt(LocalDateTime.now());
            report.setTotalRecords(0);
            report.setValidRecords(0);
            
            // Parse file
            List<ProductAnalyticsRecordDTO> parsedRecords;
            try {
                parsedRecords = fileParser.parseFile(file);
            } catch (FileParseException e) {
                log.error("Error parsing file: {}", e.getMessage());
                report.setStatus(ReportStatus.FAILED);
                report.setValidationErrors(e.getMessage());
                analyticsReportRepository.save(report);
                throw new FileUploadException("File parsing failed: " + e.getMessage(), e);
            }
            
            report.setTotalRecords(parsedRecords.size());
            
            // Enrich with product pricing and calculate metrics
            List<String> validationErrors = new ArrayList<>();
            List<ProductAnalyticsRecord> validRecords = new ArrayList<>();
            Map<Marketplace, ChannelMetricsDTO> channelMetrics = new HashMap<>();
            
            BigDecimal totalRevenue = BigDecimal.ZERO;
            BigDecimal totalProfit = BigDecimal.ZERO;
            int productCount = 0;
            
            for (ProductAnalyticsRecordDTO dto : parsedRecords) {
                try {
                    // Look up product to enrich with latest pricing (optional enrichment)
                    var productOpt = productRepository.findBySkuIgnoreCase(dto.getSku());
                    if (productOpt.isEmpty()) {
                        validationErrors.add("Row: SKU " + dto.getSku() + " not found in product catalog");
                        continue;
                    }
                    
                    ProductAnalyticsRecord record = new ProductAnalyticsRecord();
                    record.setReport(report);
                    record.setSku(dto.getSku());
                    record.setProductName(dto.getProductName());
                    record.setCategory(dto.getCategory());
                    record.setMarketplace(dto.getMarketplace());
                    record.setRevenue(dto.getRevenue());
                    record.setCogs(dto.getCogs());
                    record.setExpense(dto.getExpense());
                    record.setQuantity(dto.getQuantity());
                    record.setRecordDate(dto.getRecordDate());
                    record.setStatus(RecordStatus.VALID);
                    
                    // Calculate or use provided margin
                    BigDecimal margin = dto.getMargin();
                    if (margin == null || BigDecimal.ZERO.equals(margin)) {
                        BigDecimal netProfit = dto.getRevenue()
                            .subtract(dto.getCogs())
                            .subtract(dto.getExpense());
                        margin = dto.getRevenue().compareTo(BigDecimal.ZERO) > 0
                            ? netProfit.divide(dto.getRevenue(), 4, java.math.RoundingMode.HALF_UP)
                            : BigDecimal.ZERO;
                    }
                    record.setMargin(margin);
                    
                    // Accumulate metrics
                    totalRevenue = totalRevenue.add(dto.getRevenue());
                    BigDecimal netProfit = dto.getRevenue()
                        .subtract(dto.getCogs())
                        .subtract(dto.getExpense());
                    totalProfit = totalProfit.add(netProfit);
                    
                    // Channel metrics aggregation
                    ChannelMetricsDTO channelDTO = channelMetrics.computeIfAbsent(
                        dto.getMarketplace(),
                        k -> new ChannelMetricsDTO()
                    );
                    channelDTO.setMarketplace(dto.getMarketplace());
                    channelDTO.setRevenue(
                        (channelDTO.getRevenue() != null ? channelDTO.getRevenue() : BigDecimal.ZERO)
                            .add(dto.getRevenue())
                    );
                    channelDTO.setProfit(
                        (channelDTO.getProfit() != null ? channelDTO.getProfit() : BigDecimal.ZERO)
                            .add(netProfit)
                    );
                    channelDTO.setQuantity(
                        (channelDTO.getQuantity() != null ? channelDTO.getQuantity() : 0L) + (long) dto.getQuantity()
                    );
                    channelDTO.setProductCount(
                        (channelDTO.getProductCount() != null ? channelDTO.getProductCount() : 0L) + 1L
                    );
                    
                    // Calculate channel margin
                    if (channelDTO.getRevenue().compareTo(BigDecimal.ZERO) > 0) {
                        channelDTO.setMargin(
                            channelDTO.getProfit().divide(channelDTO.getRevenue(), 4, java.math.RoundingMode.HALF_UP)
                        );
                    }
                    
                    validRecords.add(record);
                    productCount++;
                    
                } catch (Exception e) {
                    log.warn("Error processing record for SKU {}: {}", dto.getSku(), e.getMessage());
                    validationErrors.add("SKU " + dto.getSku() + ": " + e.getMessage());
                }
            }
            
            // Update report with final stats
            report.setValidRecords(validRecords.size());
            
            // Calculate average margin
            BigDecimal averageMargin = totalRevenue.compareTo(BigDecimal.ZERO) > 0
                ? totalProfit.divide(totalRevenue, 4, java.math.RoundingMode.HALF_UP)
                : BigDecimal.ZERO;
            
            // Build summary
            KPIsDTO kpis = KPIsDTO.builder()
                .totalRevenue(totalRevenue)
                .totalProfit(totalProfit)
                .margin(averageMargin)
                .productCount((long) productCount)
                .totalQuantity(validRecords.stream().mapToLong(ProductAnalyticsRecord::getQuantity).sum())
                .build();
            
            ReportSummaryDTO summary = ReportSummaryDTO.builder()
                .totalRevenue(totalRevenue)
                .totalProfit(totalProfit)
                .averageMargin(averageMargin)
                .channelBreakdown(new ArrayList<>(channelMetrics.values()))
                .build();
            
            // Serialize summary to JSON for storage
            String summaryJson;
            try {
                summaryJson = objectMapper.writeValueAsString(summary);
                report.setSummary(summaryJson);
            } catch (Exception e) {
                log.warn("Failed to serialize summary: {}", e.getMessage());
                report.setSummary("{}");
            }
            
            if (!validationErrors.isEmpty()) {
                report.setValidationErrors(String.join("; ", validationErrors));
            }
            
            // Batch insert records
            if (!validRecords.isEmpty()) {
                for (int i = 0; i < validRecords.size(); i += BATCH_SIZE) {
                    int end = Math.min(i + BATCH_SIZE, validRecords.size());
                    List<ProductAnalyticsRecord> batch = validRecords.subList(i, end);
                    productAnalyticsRecordRepository.saveAll(batch);
                    log.debug("Saved batch of {} records", batch.size());
                }
            }
            
            // Update report status
            report.setStatus(ReportStatus.COMPLETED);
            report = analyticsReportRepository.save(report);
            
            log.info("Successfully processed upload: {} valid records, {} errors", 
                validRecords.size(), validationErrors.size());
            
            // Build response
            return UploadResponseDTO.builder()
                .reportId(report.getId())
                .fileName(report.getFileName())
                .status(report.getStatus())
                .totalRecords(report.getTotalRecords())
                .validRecords(report.getValidRecords())
                .summary(summary)
                .validationStats(ValidationStatsDTO.builder()
                    .errorCount(validationErrors.size())
                    .errors(validationErrors)
                    .build())
                .kpis(kpis)
                .build();
                
        } catch (FileUploadException e) {
            throw e;
        } catch (Exception e) {
            log.error("Unexpected error during file upload processing", e);
            throw new FileUploadException("File upload processing failed: " + e.getMessage(), e);
        }
    }
}
