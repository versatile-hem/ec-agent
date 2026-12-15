package com.ek.app.analytics.app.dto;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import com.ek.app.analytics.infra.db.ProductAnalyticsRecord.Marketplace;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DailyMetricsDTO implements Serializable {
    
    private LocalDate date;
    private LocalDate startDate;
    private LocalDate endDate;
    private String period;
    private KPIsDTO kpis;
    private List<KPIsDTO> byMarketplace;
    private List<ProductMetricsDTO> topProducts;
}
