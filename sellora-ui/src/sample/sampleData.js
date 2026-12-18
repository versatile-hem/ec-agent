// Made-up figures for the "View with sample data" button, so a new seller can see what Tamqor shows before uploading
// anything. Nothing here is ever sent to or saved on the server. The shapes match GET /api/pnl/report, and every total
// is worked out from the listings, so the sample adds up the same way real data does.
import { previousMonth } from '../format'
import { prevMonthOf } from '../lib/metrics'

const r2 = (v) => Math.round(v * 100) / 100
const GST = 18
const FEE = { FLIPKART: 0.19, MEESHO: 0.12 } // share of sales the marketplace keeps, shipping included
const RETURN_LOSS = 20 // lost per returned unit (shipping both ways, damage)
const PER_UNIT = 4
const FIXED_PER_UNIT = 8

const PRODUCTS = {
  'SAMPLE-SOCKET': { name: 'Socket cover, pack of 12', cost: 41.3 },
  'SAMPLE-CORNER': { name: 'Corner protector, pack of 12', cost: 36.5 },
  'SAMPLE-BOOK': { name: 'Sound book', cost: 163.2 },
  'SAMPLE-HELMET': { name: 'Safety helmet', cost: 62 },
  'SAMPLE-TEETHER': { name: 'Teether set', cost: 55 },
}

// channel, listing code, title, product, dispatched, rto, customer returns, cancelled, selling price, ad spend
const ROWS = [
  ['FLIPKART', 'SAMPLE_SOCKET_12', 'Socket covers, pack of 12', 'SAMPLE-SOCKET', 520, 38, 22, 6, 129, 5200],
  ['FLIPKART', 'SAMPLE_SOCKET_24', 'Socket covers, pack of 24', 'SAMPLE-SOCKET', 210, 14, 9, 2, 199, 3100],
  ['FLIPKART', 'SAMPLE_CORNER_L12', 'Corner protector, pack of 12', 'SAMPLE-CORNER', 340, 31, 18, 4, 149, 4800],
  ['FLIPKART', 'SAMPLE_BOOK_1', 'Interactive sound book', 'SAMPLE-BOOK', 410, 45, 40, 3, 249, 14500],
  ['FLIPKART', 'SAMPLE_HELMET', 'Baby safety helmet', 'SAMPLE-HELMET', 120, 16, 9, 1, 199, 2600],
  ['MEESHO', 'SAMPLE_SOCKET_12_M', 'Socket covers, pack of 12', 'SAMPLE-SOCKET', 380, 40, 25, 0, 119, 3900],
  ['MEESHO', 'SAMPLE_CORNER_L12_M', 'Corner protector, pack of 12', 'SAMPLE-CORNER', 260, 30, 14, 0, 139, 2100],
  ['MEESHO', 'SAMPLE_BOOK_M', 'Interactive sound book', 'SAMPLE-BOOK', 520, 70, 66, 0, 229, 9800],
  ['MEESHO', 'SAMPLE_TEETHER', 'Teether set', 'SAMPLE-TEETHER', 150, 12, 7, 0, 129, 900],
]

const SUM_KEYS = ['dispatchedUnits', 'returnedUnits', 'netUnits', 'salesAmount', 'settlement', 'taxCredits', 'ads', 'outputGst', 'productCost', 'returnLoss', 'perUnitExpenses', 'fixedExpenseShare', 'profit']
const total = (rows) => Object.fromEntries(SUM_KEYS.map((k) => [k, r2(rows.reduce((t, x) => t + (x[k] || 0), 0))]))

function listing([channel, sku, title, product, disp, rto, cr, canc, price, ads], scale) {
  const d = Math.round(disp * scale)
  const rt = Math.round(rto * scale)
  const c = Math.round(cr * scale)
  const net = d - rt - c
  const sales = r2(net * price)
  const settlement = r2(sales * (1 - FEE[channel]))
  const outputGst = r2((sales * GST) / (100 + GST))
  const productCost = r2(net * PRODUCTS[product].cost)
  const returnLoss = r2((rt + c) * RETURN_LOSS)
  const perUnit = r2(net * PER_UNIT)
  const fixed = r2(net * FIXED_PER_UNIT)
  const adSpend = r2(ads * 0.75 * Math.sqrt(scale))
  const profit = r2(settlement - outputGst - productCost - returnLoss - perUnit - adSpend - fixed)
  return {
    channel, channelSku: sku, title, mappedTo: product, mappingSource: 'MANUAL',
    dispatchedUnits: d, rtoUnits: rt, customerReturnUnits: c, cancelledUnits: Math.round(canc * scale), returnedUnits: rt + c, netUnits: net,
    salesAmount: sales, settlement, taxCredits: r2(sales * 0.003), ads: adSpend, outputGst, productCost, returnLoss,
    perUnitExpenses: perUnit, fixedExpenseShare: fixed, profit,
    profitPerUnit: net ? r2(profit / net) : null,
    marginPercent: sales - outputGst ? r2((profit / (sales - outputGst)) * 100) : null,
    issues: profit < 0 ? ['Loss-making this month'] : [],
  }
}

/** One month of sample figures. scale shrinks the units for the older month. */
function build(month, scale) {
  const listings = ROWS.map((r) => listing(r, scale))
  const byChannel = {}
  for (const ch of ['FLIPKART', 'MEESHO']) byChannel[ch] = total(listings.filter((l) => l.channel === ch))
  const sums = total(listings)
  const fixedTotal = sums.fixedExpenseShare
  const products = Object.entries(PRODUCTS).map(([sku, p]) => {
    const ls = listings.filter((l) => l.mappedTo === sku)
    const t = total(ls)
    return {
      itemSku: sku, itemName: p.name, unitsSold: t.netUnits, costPrice: p.cost, settlement: t.settlement, ads: t.ads, outputGst: t.outputGst,
      productCost: t.productCost, expenses: r2(t.perUnitExpenses + t.fixedExpenseShare), profit: t.profit,
      profitPerUnit: t.netUnits ? r2(t.profit / t.netUnits) : null,
    }
  }).sort((a, b) => b.profit - a.profit)
  const needsAttention = listings.filter((l) => l.issues.length).map((l) => ({ channel: l.channel, channelSku: l.channelSku, netUnits: l.netUnits, profit: l.profit, issues: l.issues }))
  return {
    month,
    sample: true,
    summary: {
      ...sums,
      fixedExpensesTotal: fixedTotal,
      perUnitExpenseRate: PER_UNIT,
      fixedExpensePerNetUnit: FIXED_PER_UNIT,
      expenseBreakup: { 'Rent and electricity': r2(fixedTotal * 0.4), 'Packing staff': r2(fixedTotal * 0.6) },
      listingsUnmapped: 0,
      listingsNeedingAttention: needsAttention.length,
      complete: true,
    },
    byChannel,
    listings,
    products,
    needsAttention,
    uploads: [
      { channel: 'FLIPKART', reportType: 'SALES', fileName: 'sample-flipkart-pnl.xlsx', rows: 5, uploadedAt: null },
      { channel: 'MEESHO', reportType: 'CATALOG_PROFIT', fileName: 'sample-meesho-catalog.csv', rows: 4, uploadedAt: null },
    ],
    settings: {},
  }
}

/** The two sample months: last month (full size) and the month before (a bit smaller). Newest first. */
export const sampleMonths = () => {
  const m0 = previousMonth()
  return [m0, prevMonthOf(m0)]
}

/** A report for any month. Months outside the sample come back empty, like a month with no upload. */
export function sampleReport(month) {
  const [m0, m1] = sampleMonths()
  if (month === m0) return build(month, 1)
  if (month === m1) return build(month, 0.82)
  return { month, summary: {}, byChannel: {}, listings: [], products: [], needsAttention: [], uploads: [], settings: {} }
}

/** Rows shaped like GET /api/pnl/trend, for the months in from..to that are sample months. */
export const sampleTrendRows = (from, to) =>
  sampleMonths().filter((m) => m >= from && m <= to).sort().map((m) => {
    const r = sampleReport(m)
    return { month: m, summary: r.summary, byChannel: r.byChannel }
  })
