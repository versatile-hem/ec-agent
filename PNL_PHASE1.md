# Monthly P&L - phase 1

Upload each month's channel reports, keep a permanent mapping from channel SKUs to EarendelKids SKUs, and get profit per listing, per product and in total.

## Monthly steps

```bash
H='Authorization: Bearer <admin JWT>'
M=2026-11

# 1. Upload the three reports (re-uploading a month replaces it)
curl -H "$H" -F file=@flipkart-pnl.xlsx         -F channel=FLIPKART -F type=SALES          -F month=$M localhost:8080/api/pnl/upload
curl -H "$H" -F file=@flipkart-ads.csv          -F channel=FLIPKART -F type=ADS            -F month=$M localhost:8080/api/pnl/upload
curl -H "$H" -F file=@meesho-catalog-summary.csv -F channel=MEESHO  -F type=CATALOG_PROFIT -F month=$M localhost:8080/api/pnl/upload

# 2. Map any new channel SKUs (only needed for SKUs not mapped before)
curl -H "$H" "localhost:8080/api/pnl/mappings/template?month=$M&onlyUnmapped=true" -o unmapped.csv
#    fill item_sku (+ qty), then:
curl -H "$H" -F file=@unmapped.csv localhost:8080/api/pnl/mappings/import

# 3. Costs (only when a price changes) and expenses
curl -H "$H" -F file=@item-costs.csv localhost:8080/api/pnl/costs/import
curl -H "$H" -X POST "localhost:8080/api/pnl/expenses/copy?from=2026-10&to=$M"     # reuse last month
curl -H "$H" -H 'Content-Type: application/json' -X POST localhost:8080/api/pnl/expenses \
     -d '{"month":"2026-11","kind":"FIXED_MONTHLY","category":"Rent","amount":15000}'
curl -H "$H" -H 'Content-Type: application/json' -X POST localhost:8080/api/pnl/expenses \
     -d '{"month":"2026-11","kind":"PER_UNIT","category":"Packaging","amount":6}'

# 4. Report
curl -H "$H" "localhost:8080/api/pnl/report?month=$M"
curl -H "$H" "localhost:8080/api/pnl/report.xlsx?month=$M" -o pnl-$M.xlsx
```

## Formula (per channel listing)

```
net sold        = dispatched - RTO - customer returns
settlement      = what the channel pays after its fees  (+ GST/TCS/TDS credits it deducted)
- ads           (Flipkart ads report ex-GST; Meesho ads with GST removed)
- output GST    = sales x rate / (100 + rate)   (sale_gst_rate of the mapped SKU)
- product cost  = net sold x (cost of each mapped SKU x qty)   cost valid in that month
- return loss   = returned units x cost x pnl.return-loss-percent   (default 0)
- per-unit exp. = dispatched units x PER_UNIT expenses (packaging...)
- fixed share   = FIXED_MONTHLY total x this listing's net units / all net units (all channels)
= profit
```

Products in a combo or pack get their share of the listing's numbers in proportion to cost.

## What each report gives

| Report | Used for | Notes |
|---|---|---|
| Flipkart P&L (.xlsx), sheet "SKU-level P&L" | units, sales, fees, bank settlement, input tax credits | Columns found by name. Flipkart's own summary Bank Settlement also subtracts ads (incl. GST), so it is lower than the SKU sheet total |
| Flipkart ads (.csv) | ad spend per SKU, summed over campaigns | Taken as excluding GST |
| Meesho catalog summary (.csv) | per Catalog ID: delivered = net sold; payout | Settlement = Final payout - ads (G) - tax component (D); D is added back as a tax credit |

## Tables

`pnl_upload`, `pnl_channel_line` (one row per channel SKU per report), `pnl_channel_sku_map` (channel SKU -> EarendelKids SKU + qty; several rows = combo), `pnl_item_cost` (cost + sale GST % with effective date), `pnl_expense` (PER_UNIT / FIXED_MONTHLY per month). Created by Hibernate (`ddl-auto=update`).

## Settings (application.properties)

`pnl.include-tax-credits`, `pnl.deduct-output-gst`, `pnl.ads-gst-rate`, `pnl.return-loss-percent`. Confirm the tax treatment with your CA.

## Not yet covered

- Meesho is per catalog, not per variant: a catalog with variants of different cost needs one mapping per catalog (use the most common variant or an average cost).
- Flipkart orders still pending in the P&L file (report says "99.8% completed") use Flipkart's projected settlement.
- Storage, recall and non-order SPF that Flipkart shows only in its summary are not allocated to SKUs.
