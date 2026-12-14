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
public class ProductMetricsDTO implements Serializable {
    
    private String sku;
    private String productName;
    private BigDecimal revenue;
    private BigDecimal profit;
    private BigDecimal margin;
    private Long quantity;
}
