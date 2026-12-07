package com.ek.app.analytics.app;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import com.ek.app.analytics.app.dto.DailyMetricsDTO;
import com.ek.app.analytics.app.dto.KPIsDTO;
import com.ek.app.analytics.app.dto.PaginatedResponse;
import com.ek.app.analytics.app.dto.ProductAnalyticsRecordDTO;
import com.ek.app.analytics.app.dto.ProductMetricsDTO;
import com.ek.app.analytics.app.dto.UploadResponseDTO;
import com.ek.app.analytics.app.exception.FileUploadException;
import com.ek.app.analytics.domain.AnalyticsUploadService;
import com.ek.app.analytics.infra.db.ProductAnalyticsRecord;
import com.ek.app.analytics.infra.db.ProductAnalyticsRecord.Marketplace;
import com.ek.app.analytics.infra.db.ProductAnalyticsRecordRepository;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

/**
 * REST Controller for Analytics API
 * Endpoints:
 * - POST /api/analytics/reports/upload - Upload analytics file (XLSX/CSV)
 * - GET /api/analytics/metrics - Query aggregated metrics with filters
 */
@RestController
@RequestMapping("/api/analytics")
@RequiredArgsConstructor
@Slf4j
public class AnalyticsController {
    
    private final AnalyticsUploadService analyticsUploadService;
    private final ProductAnalyticsRecordRepository recordRepository;
    
    /**
     * Upload analytics file (Excel/CSV) for processing
     * 
     * @param file Multipart file (XLSX format recommended)
     * @return UploadResponseDTO with report ID, status, and summary
     */
    @PostMapping("/reports/upload")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<UploadResponseDTO> uploadReport(
            @RequestParam("file") MultipartFile file) {
        try {
            log.info("Received analytics file upload: {} (size: {} bytes)", 
                file.getOriginalFilename(), file.getSize());
            
            String uploadedBy = SecurityContextHolder.getContext()
                .getAuthentication().getName();
            
            UploadResponseDTO response = analyticsUploadService.uploadAndProcess(file, uploadedBy);
            
            log.info("Analytics file processed successfully. Report ID: {}", response.getReportId());
            return ResponseEntity.status(HttpStatus.CREATED).body(response);
            
        } catch (FileUploadException e) {
            log.error("File upload failed: {}", e.getMessage());
            throw e;
        } catch (Exception e) {
            log.error("Unexpected error during file upload", e);
            throw new FileUploadException("File upload failed: " + e.getMessage(), e);
        }
    }
    
    /**
     * Query aggregated metrics with optional filters
     * 
     * Query Parameters:
     * - startDate: Start date (yyyy-MM-dd) - optional, defaults to 30 days ago
     * - endDate: End date (yyyy-MM-dd) - optional, defaults to today
     * - period: Aggregation period (DAILY|WEEKLY|MONTHLY) - optional, defaults to DAILY
     * - marketplaces: Comma-separated list of marketplaces (MEESHO,FLIPKART,AMAZON,OFFLINE) - optional
     * - page: Zero-indexed page number - optional, defaults to 0
     * - size: Page size (max 1000) - optional, defaults to 100
     * 
     * @return DailyMetricsDTO with KPIs and breakdown by marketplace
     */
    @GetMapping("/metrics")
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<DailyMetricsDTO> getMetrics(
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate startDate,
            @RequestParam(required = false) @DateTimeFormat(pattern = "yyyy-MM-dd") LocalDate endDate,
            @RequestParam(required = false, defaultValue = "DAILY") String period,
            @RequestParam(required = false) String marketplaces,
            @RequestParam(required = false, defaultValue = "0") int page,
            @RequestParam(required = false, defaultValue = "100") int size) {
        
        try {
            // Validate and set default dates
            LocalDate effectiveEndDate = endDate != null ? endDate : LocalDate.now();
            LocalDate effectiveStartDate = startDate != null ? startDate : effectiveEndDate.minusDays(30);
            
            if (size > 1000) {
                size = 1000;
            }
            
            log.info("Fetching metrics: startDate={}, endDate={}, period={}, marketplaces={}", 
                effectiveStartDate, effectiveEndDate, period, marketplaces);
            
            // Parse marketplaces filter
            List<Marketplace> marketplaceList = null;
            if (marketplaces != null && !marketplaces.trim().isEmpty()) {
                try {
                    marketplaceList = Arrays.stream(marketplaces.split(","))
                        .map(String::trim)
                        .map(String::toUpperCase)
                        .map(Marketplace::valueOf)
                        .collect(Collectors.toList());
                } catch (IllegalArgumentException e) {
                    log.error("Invalid marketplace value: {}", marketplaces);
                    throw new IllegalArgumentException(
                        "Invalid marketplace. Valid values: MEESHO, FLIPKART, AMAZON, OFFLINE");
                }
            }
            
            // Fetch records with pagination
            Page<ProductAnalyticsRecord> recordsPage;
            if (marketplaceList != null && !marketplaceList.isEmpty()) {
                recordsPage = recordRepository.findByDateRangeAndMarketplace(
                    effectiveStartDate,
                    effectiveEndDate,
                    marketplaceList,
                    PageRequest.of(page, size)
                );
            } else {
                recordsPage = recordRepository.findByDateRange(
                    effectiveStartDate,
                    effectiveEndDate,
                    PageRequest.of(page, size)
                );
            }
            
            // Build response with aggregated metrics
            DailyMetricsDTO dailyMetrics = buildDailyMetrics(
                recordsPage.getContent(),
                effectiveStartDate,
                effectiveEndDate,
                period);
            
            log.info("Retrieved {} records for metrics query", recordsPage.getTotalElements());
            
            return ResponseEntity.ok(dailyMetrics);
            
        } catch (IllegalArgumentException e) {
            log.error("Invalid query parameters: {}", e.getMessage());
            throw e;
        } catch (Exception e) {
            log.error("Error fetching metrics", e);
            throw new RuntimeException("Error fetching metrics: " + e.getMessage(), e);
        }
    }
    
    /**
     * Build daily metrics from records with aggregation by period
     */
    private DailyMetricsDTO buildDailyMetrics(
            List<ProductAnalyticsRecord> records,
            LocalDate startDate,
            LocalDate endDate,
            String period) {
        
        DailyMetricsDTO dailyMetrics = new DailyMetricsDTO();
        
        // Build KPIs
        java.math.BigDecimal totalRevenue = records.stream()
            .map(ProductAnalyticsRecord::getRevenue)
            .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
        
        java.math.BigDecimal totalProfit = records.stream()
            .map(r -> r.getRevenue()
                .subtract(r.getCogs())
                .subtract(r.getExpense()))
            .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
        
        java.math.BigDecimal averageMargin = totalRevenue.compareTo(java.math.BigDecimal.ZERO) > 0
            ? totalProfit.divide(totalRevenue, 4, java.math.RoundingMode.HALF_UP)
            : java.math.BigDecimal.ZERO;
        
        long distinctProducts = records.stream()
            .map(ProductAnalyticsRecord::getSku)
            .distinct()
            .count();
        
        long totalQuantity = records.stream()
            .mapToLong(ProductAnalyticsRecord::getQuantity)
            .sum();
        
        KPIsDTO kpis = KPIsDTO.builder()
            .totalRevenue(totalRevenue)
            .totalProfit(totalProfit)
            .margin(averageMargin)
            .productCount(distinctProducts)
            .totalQuantity(totalQuantity)
            .build();
        
        dailyMetrics.setKpis(kpis);
        dailyMetrics.setStartDate(startDate);
        dailyMetrics.setEndDate(endDate);
        dailyMetrics.setPeriod(period);
        
        // Build marketplace breakdown
        List<KPIsDTO> marketplaceMetrics = records.stream()
            .collect(Collectors.groupingBy(ProductAnalyticsRecord::getMarketplace))
            .entrySet()
            .stream()
            .map(entry -> {
                Marketplace marketplace = entry.getKey();
                List<ProductAnalyticsRecord> marketplaceRecords = entry.getValue();
                
                java.math.BigDecimal mktRevenue = marketplaceRecords.stream()
                    .map(ProductAnalyticsRecord::getRevenue)
                    .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
                
                java.math.BigDecimal mktProfit = marketplaceRecords.stream()
                    .map(r -> r.getRevenue()
                        .subtract(r.getCogs())
                        .subtract(r.getExpense()))
                    .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
                
                java.math.BigDecimal mktMargin = mktRevenue.compareTo(java.math.BigDecimal.ZERO) > 0
                    ? mktProfit.divide(mktRevenue, 4, java.math.RoundingMode.HALF_UP)
                    : java.math.BigDecimal.ZERO;
                
                return KPIsDTO.builder()
                    .totalRevenue(mktRevenue)
                    .totalProfit(mktProfit)
                    .margin(mktMargin)
                    .productCount(marketplaceRecords.stream()
                        .map(ProductAnalyticsRecord::getSku)
                        .distinct()
                        .count())
                    .totalQuantity(marketplaceRecords.stream()
                        .mapToLong(ProductAnalyticsRecord::getQuantity)
                        .sum())
                    .build();
            })
            .collect(Collectors.toList());
        dailyMetrics.setByMarketplace(marketplaceMetrics);
        
        // Build top products
        List<ProductMetricsDTO> topProducts = records.stream()
            .collect(Collectors.groupingBy(ProductAnalyticsRecord::getSku))
            .entrySet()
            .stream()
            .map(entry -> {
                String sku = entry.getKey();
                List<ProductAnalyticsRecord> skuRecords = entry.getValue();
                
                java.math.BigDecimal prodRevenue = skuRecords.stream()
                    .map(ProductAnalyticsRecord::getRevenue)
                    .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
                
                java.math.BigDecimal prodProfit = skuRecords.stream()
                    .map(r -> r.getRevenue()
                        .subtract(r.getCogs())
                        .subtract(r.getExpense()))
                    .reduce(java.math.BigDecimal.ZERO, java.math.BigDecimal::add);
                
                java.math.BigDecimal prodMargin = prodRevenue.compareTo(java.math.BigDecimal.ZERO) > 0
                    ? prodProfit.divide(prodRevenue, 4, java.math.RoundingMode.HALF_UP)
                    : java.math.BigDecimal.ZERO;
                
                return ProductMetricsDTO.builder()
                    .sku(sku)
                    .revenue(prodRevenue)
                    .profit(prodProfit)
                    .margin(prodMargin)
                    .quantity(skuRecords.stream()
                        .mapToLong(ProductAnalyticsRecord::getQuantity)
                        .sum())
                    .build();
            })
            .sorted((p1, p2) -> p2.getRevenue().compareTo(p1.getRevenue()))
            .limit(10)
            .collect(Collectors.toList());
        dailyMetrics.setTopProducts(topProducts);
        
        return dailyMetrics;
    }
}
