#!/usr/bin/env bash
# Test the Flipkart Reports API for one month's GSTR report using curl only.
# Usage (Git Bash on Windows, or Linux/Mac):
#   export FLIPKART_APP_ID=...  FLIPKART_APP_SECRET=...
#   bash scripts/test-flipkart-gstr.sh 2026-11
set -u

MONTH="${1:-2026-11}"
API="https://api.flipkart.net"
: "${FLIPKART_APP_ID:?set FLIPKART_APP_ID}"
: "${FLIPKART_APP_SECRET:?set FLIPKART_APP_SECRET}"

FROM="${MONTH}-01"
# last day of the month (GNU date in Git Bash/Linux; falls back to BSD date on Mac)
TO=$(date -d "${FROM} +1 month -1 day" +%F 2>/dev/null || date -j -v+1m -v-1d -f %F "${FROM}" +%F)

json_field() { sed -n "s/.*\"$1\"[[:space:]]*:[[:space:]]*\"\{0,1\}\([^\",}]*\)\"\{0,1\}.*/\1/p" | head -1; }

echo "1) Getting access token..."
TOKEN_JSON=$(curl -s -u "${FLIPKART_APP_ID}:${FLIPKART_APP_SECRET}" \
  "${API}/oauth-service/oauth/token?grant_type=client_credentials&scope=Seller_Api")
TOKEN=$(echo "$TOKEN_JSON" | json_field access_token)
if [ -z "$TOKEN" ]; then echo "Token FAILED: $TOKEN_JSON"; exit 1; fi
echo "   token OK"

echo "2) Requesting gst_returns_report for ${FROM} to ${TO}..."
RESP=$(curl -s -w '\nHTTP %{http_code}' -X POST "${API}/reports/gst_returns_report" \
  -H "Authorization: Bearer ${TOKEN}" -H "Content-Type: application/json" \
  -d "{\"parameters\":{\"from_date\":\"${FROM}\",\"to_date\":\"${TO}\"}}")
echo "$RESP"
REPORT_ID=$(echo "$RESP" | json_field report_id)
if [ -z "$REPORT_ID" ]; then
  echo "No report_id. HTTP 401/403 usually means the Reports API is not enabled for this app (partner-only, paid)."
  exit 1
fi

echo "3) Polling ${REPORT_ID} every 30 s (max 10 min)..."
for i in $(seq 1 20); do
  sleep 30
  DETAIL=$(curl -s "${API}/reports/${REPORT_ID}/detail" -H "Authorization: Bearer ${TOKEN}")
  STATUS=$(echo "$DETAIL" | json_field status)
  echo "   status: ${STATUS}"
  if [ "$STATUS" = "COMPLETED" ]; then
    LOCATION=$(echo "$DETAIL" | json_field location)
    OUT="flipkart-gstr-${MONTH}.download"
    curl -s -L -o "$OUT" "$LOCATION" || curl -s -L -o "$OUT" -H "Authorization: Bearer ${TOKEN}" "$LOCATION"
    echo "   downloaded -> $OUT  ($(wc -c < "$OUT") bytes). Run 'file $OUT' to see if it is zip/xlsx/csv."
    exit 0
  fi
  if [ "$STATUS" = "FAILED" ] || [ "$STATUS" = "EXPIRED" ]; then echo "$DETAIL"; exit 1; fi
done
echo "Still not ready after 10 minutes. Last detail: $DETAIL"
