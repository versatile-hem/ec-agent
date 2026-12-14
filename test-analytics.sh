#!/bin/bash

# Analytics API Test Script
# Tests the Analytics module Phase 1 endpoints

BASE_URL="http://localhost:8080"
CONTENT_TYPE="Content-Type: application/json"

echo "=========================================="
echo "Analytics Module Phase 1 Test"
echo "=========================================="
echo ""

# Step 1: Authenticate and get JWT token
echo "STEP 1: Authenticate User"
echo "-------------------------------------------------------------"
LOGIN_RESPONSE=$(curl -s -X POST "$BASE_URL/api/auth/login" \
  -H "$CONTENT_TYPE" \
  -d '{
    "username": "admin@nexo.com",
    "password": "admin123"
  }')

echo "$LOGIN_RESPONSE" | jq '.'
TOKEN=$(echo "$LOGIN_RESPONSE" | jq -r '.token')
echo ""
echo "Token obtained: ${TOKEN:0:50}..."
echo ""
echo ""

if [ -z "$TOKEN" ] || [ "$TOKEN" = "null" ]; then
  echo "ERROR: Failed to obtain JWT token"
  exit 1
fi

# Step 2: Test GET /api/analytics/metrics (no file needed)
echo "STEP 2: Test GET /api/analytics/metrics (Date Range Query)"
echo "-------------------------------------------------------------"
METRICS_RESPONSE=$(curl -s -X GET "$BASE_URL/api/analytics/metrics?startDate=2026-05-01&endDate=2026-05-16&period=DAILY" \
  -H "Authorization: Bearer $TOKEN")

echo "$METRICS_RESPONSE" | jq '.'
echo ""
echo ""

# Step 3: Create a sample Excel file for testing
echo "STEP 3: Create Sample Analytics File"
echo "-------------------------------------------------------------"

cat > /tmp/sample-analytics.csv << 'EOF'
SKU,Product Name,Category,Marketplace,Revenue,COGS,Expense,Quantity,Days In Stock,Date
SKU001,Product A,Electronics,FLIPKART,5000.00,2000.00,500.00,10,15,2026-05-15
SKU002,Product B,Fashion,AMAZON,3000.00,1000.00,300.00,5,20,2026-05-15
SKU003,Product C,Home,MEESHO,2000.00,800.00,200.00,8,10,2026-05-15
SKU004,Product D,Books,OFFLINE,1500.00,600.00,150.00,3,5,2026-05-15
SKU005,Product E,Electronics,FLIPKART,7000.00,2500.00,700.00,15,25,2026-05-14
SKU006,Product F,Fashion,AMAZON,4000.00,1500.00,400.00,10,12,2026-05-14
SKU007,Product G,Home,MEESHO,2500.00,900.00,250.00,6,18,2026-05-14
EOF

echo "Sample CSV file created: /tmp/sample-analytics.csv"
echo ""

# Note: CSV files are typically converted to XLSX for actual testing
# For now we'll inform the user about the expected file format
echo "Note: The endpoint expects XLSX format. For actual testing, convert CSV to XLSX."
echo "Format: SKU | Product Name | Category | Marketplace | Revenue | COGS | Expense | Quantity | Days In Stock | Date"
echo ""
echo ""

echo "=========================================="
echo "Test Summary"
echo "=========================================="
echo "✓ Authentication: SUCCESS"
echo "✓ GET /api/analytics/metrics: Tested"
echo ""
echo "Next Steps:"
echo "1. Convert CSV to XLSX format using Excel or a tool like ssconvert"
echo "2. Run: curl -X POST http://localhost:8080/api/analytics/reports/upload \\"
echo "        -H 'Authorization: Bearer \$TOKEN' \\"
echo "        -F 'file=@sample-analytics.xlsx'"
echo ""
