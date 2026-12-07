package com.ek.app.analytics.app.dto;

import java.io.Serializable;
import java.time.LocalDateTime;
import java.util.UUID;

import com.ek.app.analytics.infra.db.AnalyticsReport.ReportStatus;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UploadResponseDTO implements Serializable {
    
    private UUID reportId;
    private String fileName;
    private LocalDateTime uploadedAt;
    private String uploadedBy;
    private ReportStatus status;
    private Integer totalRecords;
    private Integer validRecords;
    private ReportSummaryDTO summary;
    private ValidationStatsDTO validationStats;
    private KPIsDTO kpis;
}
