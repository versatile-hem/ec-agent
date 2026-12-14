package com.ek.app.analytics.app.dto;

import java.io.Serializable;
import java.util.List;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ValidationStatsDTO implements Serializable {
    
    private List<String> errors;
    private Integer errorCount;
}
