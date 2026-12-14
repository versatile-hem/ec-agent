package com.ek.app.analytics.app.dto;

import java.io.Serializable;
import java.math.BigDecimal;
import java.time.LocalDate;

import com.ek.app.analytics.infra.db.ProductAnalyticsRecord.Marketplace;
import com.ek.app.analytics.infra.db.ProductAnalyticsRecord.RecordStatus;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProductAnalyticsRecordDTO implements Serializable {
    
    private String sku;
    private String productName;
    private String category;
    private Marketplace marketplace;
    private BigDecimal revenue;
    private BigDecimal cogs;
    private BigDecimal expense;
    private Integer quantity;
    private BigDecimal grossProfit;
    private BigDecimal netProfit;
    private BigDecimal margin;
    private LocalDate recordDate;
    private Integer daysInStock;
    private RecordStatus status;
    private String validationErrors;
}
