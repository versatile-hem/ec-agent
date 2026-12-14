package com.ek.app.analytics.infra.db;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import com.ek.app.analytics.infra.db.ProductAnalyticsRecord.Marketplace;
import com.ek.app.analytics.infra.db.ProductAnalyticsRecord.RecordStatus;

@Repository
public interface ProductAnalyticsRecordRepository extends JpaRepository<ProductAnalyticsRecord, UUID> {
    
    Optional<ProductAnalyticsRecord> findById(UUID id);
    
    Page<ProductAnalyticsRecord> findByReport(AnalyticsReport report, Pageable pageable);
    
    Page<ProductAnalyticsRecord> findByReportAndStatus(AnalyticsReport report, RecordStatus status, Pageable pageable);
    
    Page<ProductAnalyticsRecord> findBySkuAndMarketplaceAndRecordDate(
        String sku, 
        Marketplace marketplace, 
        LocalDate recordDate, 
        Pageable pageable
    );
    
    @Query("SELECT par FROM ProductAnalyticsRecord par WHERE par.recordDate >= :startDate AND par.recordDate <= :endDate ORDER BY par.recordDate DESC")
    Page<ProductAnalyticsRecord> findByDateRange(
        @Param("startDate") LocalDate startDate,
        @Param("endDate") LocalDate endDate,
        Pageable pageable
    );
    
    @Query("SELECT par FROM ProductAnalyticsRecord par WHERE par.recordDate >= :startDate AND par.recordDate <= :endDate AND par.marketplace = :marketplace ORDER BY par.recordDate DESC")
    Page<ProductAnalyticsRecord> findByDateRangeAndMarketplace(
        @Param("startDate") LocalDate startDate,
        @Param("endDate") LocalDate endDate,
        @Param("marketplace") Marketplace marketplace,
        Pageable pageable
    );
    
    @Query("SELECT par FROM ProductAnalyticsRecord par WHERE par.recordDate >= :startDate AND par.recordDate <= :endDate AND par.marketplace IN :marketplaces ORDER BY par.recordDate DESC")
    Page<ProductAnalyticsRecord> findByDateRangeAndMarketplace(
        @Param("startDate") LocalDate startDate,
        @Param("endDate") LocalDate endDate,
        @Param("marketplaces") List<Marketplace> marketplaces,
        Pageable pageable
    );
    
    @Query("SELECT par FROM ProductAnalyticsRecord par WHERE par.sku = :sku AND par.recordDate >= :startDate AND par.recordDate <= :endDate ORDER BY par.recordDate DESC")
    Page<ProductAnalyticsRecord> findBySkuAndDateRange(
        @Param("sku") String sku,
        @Param("startDate") LocalDate startDate,
        @Param("endDate") LocalDate endDate,
        Pageable pageable
    );
    
    @Query("SELECT par FROM ProductAnalyticsRecord par WHERE par.margin >= :minMargin AND par.recordDate >= :startDate AND par.recordDate <= :endDate ORDER BY par.recordDate DESC")
    Page<ProductAnalyticsRecord> findByMarginAndDateRange(
        @Param("minMargin") BigDecimal minMargin,
        @Param("startDate") LocalDate startDate,
        @Param("endDate") LocalDate endDate,
        Pageable pageable
    );
    
    @Query(value = "SELECT sku, SUM(revenue) as total_revenue, SUM(net_profit) as total_profit, AVG(margin) as avg_margin, SUM(quantity) as total_qty " +
           "FROM product_analytics_record WHERE record_date >= :startDate AND record_date <= :endDate GROUP BY sku ORDER BY total_profit DESC LIMIT :limit",
           nativeQuery = true)
    List<Object[]> findTopProductsBySales(
        @Param("startDate") LocalDate startDate,
        @Param("endDate") LocalDate endDate,
        @Param("limit") int limit
    );
}
