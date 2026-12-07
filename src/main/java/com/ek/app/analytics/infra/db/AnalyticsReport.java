package com.ek.app.analytics.infra.db;

import java.time.LocalDateTime;
import java.util.UUID;

import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.type.SqlTypes;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

/**
 * Analytics Report Entity - Tracks uploaded analytics files and their processing status
 */
@Entity
@Table(name = "analytics_report", indexes = {
    @Index(name = "idx_status", columnList = "status"),
    @Index(name = "idx_uploaded_by", columnList = "uploaded_by"),
    @Index(name = "idx_uploaded_at", columnList = "uploaded_at")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AnalyticsReport {
    
    @Id
    @GeneratedValue
    @Column(columnDefinition = "UUID")
    private UUID id;
    
    @Column(name = "file_name", nullable = false)
    private String fileName;
    
    @Column(name = "uploaded_by", nullable = false)
    private String uploadedBy;
    
    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false)
    @Builder.Default
    private ReportStatus status = ReportStatus.PROCESSING;
    
    @Column(name = "total_records")
    @Builder.Default
    private Integer totalRecords = 0;
    
    @Column(name = "valid_records")
    @Builder.Default
    private Integer validRecords = 0;
    
    @Column(name = "duplicate_records")
    @Builder.Default
    private Integer duplicateRecords = 0;
    
    @Column(name = "summary")
    @JdbcTypeCode(SqlTypes.JSON)
    private String summary;
    
    @Column(name = "validation_errors", columnDefinition = "TEXT")
    private String validationErrors;
    
    @CreationTimestamp
    @Column(name = "uploaded_at", nullable = false, updatable = false)
    private LocalDateTime uploadedAt;
    
    public enum ReportStatus {
        PROCESSING, COMPLETED, FAILED
    }
}
