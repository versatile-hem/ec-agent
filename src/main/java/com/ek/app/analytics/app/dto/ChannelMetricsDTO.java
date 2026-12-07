package com.ek.app.analytics.app.dto;

import java.io.Serializable;
import java.math.BigDecimal;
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
public class ChannelMetricsDTO implements Serializable {
    
    private Marketplace marketplace;
    private BigDecimal revenue;
    private BigDecimal profit;
    private BigDecimal margin;
    private Long quantity;
    private Long productCount;
}
