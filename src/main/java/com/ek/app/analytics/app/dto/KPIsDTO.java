package com.ek.app.analytics.app.dto;

import java.io.Serializable;
import java.math.BigDecimal;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class KPIsDTO implements Serializable {
    
    private BigDecimal totalRevenue;
    private BigDecimal totalProfit;
    private BigDecimal totalExpense;
    private BigDecimal margin;
    private Long productCount;
    private Long totalQuantity;
}
