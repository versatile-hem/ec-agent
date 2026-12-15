# Tamqor (UI)

React + Vite front end for the ec-agent API. After login it opens the app under `#/app`: a Command Center, then Sales, Marketing, Operations, Finance (P&L, Expenses, GST), Catalogue (products and costs, SKU mapping), Upload reports, Settings and a locked Inventory page. The menu, routes and who may open each page are in `src/config/nav.js` and `src/app/routes.jsx`.

Month, compare and channel live in the URL, so every page and every link keeps the same selection. The shared numbers (net revenue, contribution, return rates and so on) are computed in one place, `src/lib/metrics.js`, with tests: `npm test`.

## Run it

Start the Spring Boot app on port 8080 (branch `feature/pnl-phase1`), then:

```bash
cd sellora-ui   # the folder keeps its old name
npm install
npm run dev
```

Open http://localhost:5173 and log in with your admin account. The dev server proxies `/api` to `http://localhost:8080`; use `PNL_API=http://host:port npm run dev` for another address. To point a built copy at a different API, set `VITE_API_BASE_URL` before `npm run build`; leave it unset to call the same site, which is what the Docker setup uses.

`npm run build` writes the static files to `dist/`.
