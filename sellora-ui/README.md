# Tamqor (UI)

React + Vite front end for the ec-agent API. It has one module today, P&L. Add another by adding an entry to `MODULES` in `src/App.jsx` and a page component for it.

## P&L

1. **Upload:** pick the month, then upload the Flipkart P&L (.xlsx), the Flipkart ads (.csv) and the Meesho catalog (.csv).
2. **Report:** profit by channel, by product and by listing, the listings that need attention, and a button to download the Excel file.

Product costs, SKU mappings and expenses are not edited here yet. Use the `/api/pnl/costs`, `/api/pnl/mappings` and `/api/pnl/expenses` endpoints (see `PNL_PHASE1.md`).

## Run it

Start the Spring Boot app on port 8080 (branch `feature/pnl-phase1`), then:

```bash
cd sellora-ui   # the folder keeps its old name
npm install
npm run dev
```

Open http://localhost:5173 and log in with your admin account. The dev server proxies `/api` to `http://localhost:8080`; use `PNL_API=http://host:port npm run dev` for another address.

`npm run build` writes the static files to `dist/`.
