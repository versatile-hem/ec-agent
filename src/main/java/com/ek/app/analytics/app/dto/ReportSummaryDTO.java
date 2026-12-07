package com.ek.app.analytics.app.dto;

import java.io.Serializable;
import java.math.BigDecimal;
import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ReportSummaryDTO implements Serializable {
    
    private BigDecimal totalRevenue;
    private BigDecimal totalProfit;
    private BigDecimal totalExpense;
    private BigDecimal averageMargin;
    private Integer totalRecords;
    private Integer validRecords;
    private Integer updatedRecords;
    private Integer duplicateRecords;
    private Integer newProducts;
    private List<ChannelMetricsDTO> channelBreakdown;
}
