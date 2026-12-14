package com.ek.app.analytics.infra.db;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Product Analytics Record - Individual analytics data points from uploaded reports
 */
@Entity
@Table(name = "product_analytics_record", indexes = {
    @Index(name = "idx_sku", columnList = "sku"),
    @Index(name = "idx_marketplace", columnList = "marketplace"),
    @Index(name = "idx_record_date", columnList = "record_date"),
    @Index(name = "idx_status", columnList = "status"),
    @Index(name = "idx_report_id", columnList = "report_id")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProductAnalyticsRecord {
    
    @Id
    @GeneratedValue
    @Column(columnDefinition = "UUID")
    private UUID id;
    
    @ManyToOne(optional = false)
    @JoinColumn(name = "report_id", nullable = false, foreignKey = @ForeignKey(name = "fk_report_id"))
    private AnalyticsReport report;
    
    @Column(name = "sku", length = 50, nullable = false)
    private String sku;
    
    @Column(name = "product_name", length = 255)
    private String productName;
    
    @Column(name = "category", length = 255)
    private String category;
    
    @Enumerated(EnumType.STRING)
    @Column(name = "marketplace", nullable = false)
    private Marketplace marketplace;
    
    @Column(name = "revenue", precision = 15, scale = 2)
    private BigDecimal revenue;
    
    @Column(name = "cogs", precision = 15, scale = 2)
    private BigDecimal cogs;
    
    @Column(name = "expense", precision = 15, scale = 2)
    private BigDecimal expense;
    
    @Column(name = "quantity")
    private Integer quantity;
    
    @Column(name = "gross_profit", precision = 15, scale = 2)
    private BigDecimal grossProfit;
    
    @Column(name = "net_profit", precision = 15, scale = 2)
    private BigDecimal netProfit;
    
    @Column(name = "margin", precision = 5, scale = 4)
    private BigDecimal margin;
    
    @Column(name = "record_date")
    private LocalDate recordDate;
    
    @Column(name = "days_in_stock")
    private Integer daysInStock;
    
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    @Builder.Default
    private RecordStatus status = RecordStatus.VALID;
    
    @Column(name = "validation_errors", columnDefinition = "TEXT")
    private String validationErrors;
    
    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
    
    public enum RecordStatus {
        VALID, UPDATED, DUPLICATE, FAILED
    }
    
    public enum Marketplace {
        MEESHO, FLIPKART, AMAZON, OFFLINE
    }
}
