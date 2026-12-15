package com.ek.app.analytics.domain;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import com.ek.app.analytics.app.dto.ProductAnalyticsRecordDTO;
import com.ek.app.analytics.app.exception.FileParseException;
import com.ek.app.analytics.infra.db.ProductAnalyticsRecord.Marketplace;

import lombok.extern.slf4j.Slf4j;

/**
 * Parses Excel/CSV files containing analytics data
 * Expected columns: SKU | Product Name | Category | Marketplace | Revenue | COGS | Expense | Quantity | Days In Stock | Date
 */
@Component
@Slf4j
public class AnalyticsFileParser {
    
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd");
    private static final int MAX_FILE_SIZE = 50 * 1024 * 1024; // 50MB
    
    public List<ProductAnalyticsRecordDTO> parseFile(MultipartFile file) throws FileParseException {
        try {
            if (file.isEmpty()) {
                throw new FileParseException("File is empty");
            }
            
            if (file.getSize() > MAX_FILE_SIZE) {
                throw new FileParseException("File size exceeds 50MB limit");
            }
            
            String fileName = file.getOriginalFilename();
            if (fileName == null || (!fileName.endsWith(".xlsx") && !fileName.endsWith(".xls"))) {
                throw new FileParseException("Only Excel files (.xlsx, .xls) are supported");
            }
            
            List<ProductAnalyticsRecordDTO> records = new ArrayList<>();
            
            try (Workbook workbook = new XSSFWorkbook(file.getInputStream())) {
                Sheet sheet = workbook.getSheetAt(0);
                
                if (sheet == null) {
                    throw new FileParseException("No sheet found in workbook");
                }
                
                int rowCount = 0;
                for (Row row : sheet) {
                    rowCount++;
                    
                    // Skip header row
                    if (rowCount == 1) {
                        continue;
                    }
                    
                    try {
                        ProductAnalyticsRecordDTO record = parseRow(row, rowCount);
                        if (record != null) {
                            records.add(record);
                        }
                    } catch (Exception e) {
                        log.warn("Error parsing row {}: {}", rowCount, e.getMessage());
                        // Continue processing remaining rows
                    }
                }
                
                if (records.isEmpty()) {
                    throw new FileParseException("No valid records found in file");
                }
                
                log.info("Successfully parsed {} records from file: {}", records.size(), fileName);
                return records;
            }
        } catch (IOException e) {
            throw new FileParseException("Failed to read file: " + e.getMessage(), e);
        }
    }
    
    private ProductAnalyticsRecordDTO parseRow(Row row, int rowNumber) throws Exception {
        // Column mapping: 0=SKU, 1=Product, 2=Category, 3=Marketplace, 4=Revenue, 5=COGS, 6=Expense, 7=Quantity, 8=DaysInStock, 9=Date
        
        String sku = getCellValue(row, 0);
        if (sku == null || sku.trim().isEmpty()) {
            log.warn("Row {}: SKU is empty, skipping", rowNumber);
            return null;
        }
        
        if (sku.length() > 50) {
            throw new Exception("SKU exceeds 50 character limit");
        }
        
        String productName = getCellValue(row, 1);
        if (productName == null || productName.trim().isEmpty()) {
            throw new Exception("Product name is required");
        }
        
        String category = getCellValue(row, 2);
        
        String marketplaceStr = getCellValue(row, 3);
        if (marketplaceStr == null || marketplaceStr.trim().isEmpty()) {
            throw new Exception("Marketplace is required");
        }
        
        Marketplace marketplace;
        try {
            marketplace = Marketplace.valueOf(marketplaceStr.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new Exception("Invalid marketplace: " + marketplaceStr + ". Must be MEESHO|FLIPKART|AMAZON|OFFLINE");
        }
        
        BigDecimal revenue = getBigDecimalValue(row, 4);
        if (revenue == null || revenue.compareTo(BigDecimal.ZERO) < 0) {
            throw new Exception("Revenue must be a non-negative number");
        }
        
        BigDecimal cogs = getBigDecimalValue(row, 5);
        if (cogs == null) {
            cogs = BigDecimal.ZERO;
        }
        
        BigDecimal expense = getBigDecimalValue(row, 6);
        if (expense == null) {
            expense = BigDecimal.ZERO;
        }
        
        Integer quantity = getIntValue(row, 7);
        if (quantity == null || quantity < 0) {
            quantity = 0;
        }
        
        Integer daysInStock = getIntValue(row, 8);
        
        String dateStr = getCellValue(row, 9);
        LocalDate recordDate = null;
        if (dateStr != null && !dateStr.trim().isEmpty()) {
            try {
                recordDate = LocalDate.parse(dateStr, DATE_FORMATTER);
            } catch (Exception e) {
                log.warn("Invalid date format in row {}: {}", rowNumber, dateStr);
                recordDate = LocalDate.now();
            }
        } else {
            recordDate = LocalDate.now();
        }
        
        // Calculate profits and margin
        BigDecimal grossProfit = revenue.subtract(cogs).subtract(expense);
        BigDecimal netProfit = grossProfit;
        BigDecimal margin = revenue.compareTo(BigDecimal.ZERO) > 0 
            ? netProfit.divide(revenue, 4, java.math.RoundingMode.HALF_UP)
            : BigDecimal.ZERO;
        
        return ProductAnalyticsRecordDTO.builder()
            .sku(sku.trim())
            .productName(productName.trim())
            .category(category != null ? category.trim() : null)
            .marketplace(marketplace)
            .revenue(revenue)
            .cogs(cogs)
            .expense(expense)
            .quantity(quantity)
            .grossProfit(grossProfit)
            .netProfit(netProfit)
            .margin(margin)
            .recordDate(recordDate)
            .daysInStock(daysInStock)
            .build();
    }
    
    private String getCellValue(Row row, int columnIndex) {
        Cell cell = row.getCell(columnIndex);
        if (cell == null) {
            return null;
        }
        
        if (cell.getCellType() == CellType.STRING) {
            return cell.getStringCellValue();
        } else if (cell.getCellType() == CellType.NUMERIC) {
            return String.valueOf((long) cell.getNumericCellValue());
        }
        
        return null;
    }
    
    private BigDecimal getBigDecimalValue(Row row, int columnIndex) {
        Cell cell = row.getCell(columnIndex);
        if (cell == null) {
            return null;
        }
        
        if (cell.getCellType() == CellType.NUMERIC) {
            return BigDecimal.valueOf(cell.getNumericCellValue());
        } else if (cell.getCellType() == CellType.STRING) {
            try {
                return new BigDecimal(cell.getStringCellValue());
            } catch (NumberFormatException e) {
                return null;
            }
        }
        
        return null;
    }
    
    private Integer getIntValue(Row row, int columnIndex) {
        Cell cell = row.getCell(columnIndex);
        if (cell == null) {
            return null;
        }
        
        if (cell.getCellType() == CellType.NUMERIC) {
            return (int) cell.getNumericCellValue();
        } else if (cell.getCellType() == CellType.STRING) {
            try {
                return Integer.parseInt(cell.getStringCellValue());
            } catch (NumberFormatException e) {
                return null;
            }
        }
        
        return null;
    }
}
