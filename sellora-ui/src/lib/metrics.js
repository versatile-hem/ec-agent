// Derived numbers for every page. Pure functions: no React, no fetching, so they can be unit-tested.
// Percentages are returned as plain percent numbers (12.5 means 12.5%). A ratio that cannot be
// computed (divide by zero) is null, and the pages show a dash for null instead of a made-up 0.

const n = (v) => (typeof v === 'number' && Number.isFinite(v) ? v : 0)
const sum = (rows, key) => (rows || []).reduce((t, r) => t + n(r?.[key]), 0)
const ratio = (a, b) => (n(b) !== 0 ? (n(a) / n(b)) * 100 : null)

// ---------------------------------------------------------------- headline figures

/** Sales without the GST inside the price. */
export const netRevenue = (s) => (s ? n(s.salesAmount) - n(s.outputGst) : null)

/** Profit as a share of net revenue. */
export const netMargin = (s) => (s ? ratio(s.profit, netRevenue(s)) : null)

/** Units that came back (RTO and customer returns) as a share of units dispatched. */
export const returnRate = (s) => (s ? ratio(s.returnedUnits, s.dispatchedUnits) : null)

/** Failed deliveries (RTO) as a share of dispatched units, from the listing rows. */
export const rtoRate = (listings) => ratio(sum(listings, 'rtoUnits'), sum(listings, 'dispatchedUnits'))

/** Customer returns as a share of dispatched units, from the listing rows. */
export const customerReturnRate = (listings) => ratio(sum(listings, 'customerReturnUnits'), sum(listings, 'dispatchedUnits'))

export const adsPctOfSales = (s) => (s ? ratio(s.ads, s.salesAmount) : null)

export const taxCreditsTotal = (listings) => sum(listings, 'taxCredits')

/** "Marketplace fees & deductions" as a share of sales: (sales - settlement + tax credits) / sales. */
export const feesPct = (s, taxCredits) => (s ? ratio(n(s.salesAmount) - n(s.settlement) + n(taxCredits), s.salesAmount) : null)

/** The amount of "Marketplace fees & deductions" in rupees, same formula as feesPct. */
export const feesAmount = (s, taxCredits) => (s ? n(s.salesAmount) - n(s.settlement) + n(taxCredits) : null)

/** What a listing earns before ads and fixed costs. */
export const contribution = (l) =>
  n(l.settlement) - n(l.outputGst) - n(l.productCost) - n(l.returnLoss) - n(l.perUnitExpenses)

/** True when the ads on a listing cost more than the listing earns: the ads make it lose money. */
export const adsAboveContribution = (l) => n(l.ads) > 0 && n(l.ads) > contribution(l)

export const avgSellingPrice = (s) => (s && n(s.netUnits) > 0 ? n(s.salesAmount) / n(s.netUnits) : null)

// ---------------------------------------------------------------- products

/** Splits "EK_EBOOK x1 + EK_X x2" (the report's mappedTo text) into [{ sku, qty }]. */
export function parseMappedTo(text) {
  if (!text) return []
  return String(text)
    .split('+')
    .map((part) => part.trim())
    .filter(Boolean)
    .map((part) => {
      const m = part.match(/^(.*?)\s+x\s*([\d.]+)$/i)
      return m ? { sku: m[1].trim(), qty: Number(m[2]) || 1 } : { sku: part, qty: 1 }
    })
}

/**
 * Net revenue per product, worked out from the listings. A listing that maps to one product gives it all of
 * its net revenue; a combo listing is split between its products by quantity. Unmapped listings count for no product.
 * Returns Map(itemSku -> { revenue, units }).
 */
export function productRevenue(listings) {
  const out = new Map()
  for (const l of listings || []) {
    const parts = parseMappedTo(l.mappedTo)
    if (!parts.length) continue
    const weight = parts.reduce((t, p) => t + p.qty, 0) || 1
    const rev = n(l.salesAmount) - n(l.outputGst)
    for (const p of parts) {
      const cur = out.get(p.sku) || { revenue: 0, units: 0 }
      cur.revenue += (rev * p.qty) / weight
      cur.units += n(l.netUnits) * p.qty
      out.set(p.sku, cur)
    }
  }
  return out
}

/** The product with the biggest share of net revenue: { sku, share (percent) }, or null. */
export function topSkuShare(report) {
  const total = report?.summary ? netRevenue(report.summary) : 0
  if (!total || total <= 0) return null
  let best = null
  for (const [sku, v] of productRevenue(report.listings)) {
    if (!best || v.revenue > best.revenue) best = { sku, revenue: v.revenue }
  }
  return best ? { sku: best.sku, share: (best.revenue / total) * 100 } : null
}

/** Product rows built from listing rows, used when the report is narrowed to one channel (products[] has no channel split). */
export function productsFromListings(listings) {
  const byKey = new Map()
  for (const l of listings || []) {
    if (!l.mappedTo) continue
    const cur = byKey.get(l.mappedTo) || {
      itemSku: l.mappedTo, itemName: l.mappedTo, unitsSold: 0, costPrice: null,
      settlement: 0, ads: 0, outputGst: 0, productCost: 0, expenses: 0, profit: 0, profitPerUnit: null,
    }
    cur.unitsSold += n(l.netUnits)
    cur.settlement += n(l.settlement)
    cur.ads += n(l.ads)
    cur.outputGst += n(l.outputGst)
    cur.productCost += n(l.productCost)
    cur.expenses += n(l.perUnitExpenses) + n(l.fixedExpenseShare) + n(l.returnLoss)
    cur.profit += n(l.profit)
    byKey.set(l.mappedTo, cur)
  }
  return [...byKey.values()].map((p) => ({ ...p, profitPerUnit: p.unitsSold > 0 ? p.profit / p.unitsSold : null }))
}

/** { best, worst } lists of products by profit. Products that sold nothing are left out; no product is in both lists. */
export function topBottom(products, count = 5) {
  const sold = (products || []).filter((p) => n(p.unitsSold) > 0 || n(p.profit) !== 0)
  const sorted = [...sold].sort((a, b) => n(b.profit) - n(a.profit))
  return { best: sorted.slice(0, count), worst: sorted.slice(count).slice(-count).reverse() }
}

// ---------------------------------------------------------------- channel filter

const ZERO = { dispatchedUnits: 0, returnedUnits: 0, netUnits: 0, salesAmount: 0, settlement: 0, ads: 0, outputGst: 0, productCost: 0, returnLoss: 0, perUnitExpenses: 0, fixedExpenseShare: 0, profit: 0 }

/** The report narrowed to one channel ('ALL' or empty returns it unchanged). Summary, listings and products stay consistent. */
export function scopeReport(report, channel) {
  if (!report || !channel || channel === 'ALL') return report || null
  const listings = (report.listings || []).filter((l) => l.channel === channel)
  const summary = {
    ...report.summary,
    ...(report.byChannel?.[channel] || ZERO),
    listingsUnmapped: listings.filter((l) => l.mappingSource === 'UNMAPPED').length,
    listingsNeedingAttention: listings.filter((l) => (l.issues || []).length > 0).length,
  }
  return {
    ...report,
    summary,
    listings,
    products: productsFromListings(listings),
    needsAttention: (report.needsAttention || []).filter((x) => x.channel === channel),
    uploads: (report.uploads || []).filter((u) => u.channel === channel),
  }
}

/** True when this month has any uploaded report. A month without data must show dashes, not zeros. */
export const hasData = (report) => !!report && ((report.uploads || []).length > 0 || n(report.summary?.dispatchedUnits) > 0)

// ---------------------------------------------------------------- month on month

/**
 * Compares a value with last month's. mode 'pct' gives the percent change, 'pts' the difference in percentage points.
 * goodWhen says which direction is good ('up' for profit, 'down' for returns). Returns null when it cannot be compared.
 */
export function change(current, previous, { mode = 'pct', goodWhen = 'up' } = {}) {
  if (current == null || previous == null) return null
  if (mode === 'pct' && previous === 0) return null
  const delta = mode === 'pts' ? current - previous : ((current - previous) / Math.abs(previous)) * 100
  const direction = Math.abs(delta) < 0.05 ? 'flat' : delta > 0 ? 'up' : 'down'
  const good = direction === 'flat' ? null : direction === goodWhen
  return { delta, direction, good, mode }
}

// ---------------------------------------------------------------- status dots

/**
 * 'green' | 'amber' | 'red' | 'na' for a value against a rule { amber, red, higherIsWorse }.
 * Returns: higherIsWorse true means a value at or above `red` is red. For margin (higherIsWorse false) a value below `red` is red.
 */
export function statusFor(value, rule) {
  if (value == null || !rule) return 'na'
  const worse = rule.higherIsWorse !== false
  if (worse) return value >= rule.red ? 'red' : value >= rule.amber ? 'amber' : 'green'
  return value < rule.red ? 'red' : value < rule.amber ? 'amber' : 'green'
}

const RANK = { na: 0, green: 1, amber: 2, red: 3 }
export const worstStatus = (list) => list.reduce((w, s) => (RANK[s] > RANK[w] ? s : w), 'na')

// ---------------------------------------------------------------- needs action

/**
 * One row per listing that needs attention, biggest rupee impact first.
 * Reasons: ads above contribution, a loss, no mapping, no cost, plus any other issue text the server gave.
 * impact: ads over contribution, or the loss, or (for listings whose profit cannot be trusted) the settlement at stake.
 */
export function needsActionItems(report) {
  if (!report) return []
  const byKey = new Map()
  const add = (l, reason, kind, impact) => {
    const key = `${l.channel}|${l.channelSku}`
    const cur = byKey.get(key) || { key, channel: l.channel, channelSku: l.channelSku, title: l.title || '', reasons: [], kinds: [], impact: 0, netUnits: n(l.netUnits), profit: n(l.profit) }
    if (!cur.reasons.includes(reason)) {
      cur.reasons.push(reason)
      cur.kinds.push(kind)
    }
    cur.impact = Math.max(cur.impact, impact)
    byKey.set(key, cur)
  }
  const byListing = new Map((report.listings || []).map((l) => [`${l.channel}|${l.channelSku}`, l]))
  for (const l of report.listings || []) {
    if (adsAboveContribution(l)) add(l, 'Ads cost more than this listing earns', 'ads', Math.max(0, n(l.ads) - contribution(l)))
    if (n(l.profit) < 0) add(l, 'Loss-making this month', 'loss', Math.abs(n(l.profit)))
    for (const text of l.issues || []) {
      const kind = /not mapped/i.test(text) ? 'unmapped' : /no cost/i.test(text) ? 'cost' : 'other'
      add(l, text, kind, kind === 'other' ? Math.abs(n(l.profit)) : Math.max(0, n(l.settlement)))
    }
  }
  for (const a of report.needsAttention || []) {
    const l = byListing.get(`${a.channel}|${a.channelSku}`) || a
    for (const text of a.issues || []) {
      const kind = /not mapped/i.test(text) ? 'unmapped' : /no cost/i.test(text) ? 'cost' : 'other'
      add(l, text, kind, kind === 'other' ? Math.abs(n(a.profit)) : Math.max(0, n(l.settlement)))
    }
  }
  return [...byKey.values()].sort((a, b) => b.impact - a.impact)
}

/** Product SKUs the report says have no cost price this month. */
export function productsMissingCost(report) {
  const out = new Set()
  for (const l of report?.listings || []) {
    for (const text of l.issues || []) {
      const m = text.match(/No cost price for (\S+)/i)
      if (m) out.add(m[1])
    }
  }
  return [...out]
}

// ---------------------------------------------------------------- P&L lines and trend

/** The money lines of one P&L column, in waterfall order. summary is a summary or byChannel object; listings are that column's rows. */
export function pnlLines(summary, listings) {
  const s = summary || ZERO
  const credits = taxCreditsTotal(listings)
  const fees = feesAmount(s, credits)
  const expenses = n(s.perUnitExpenses) + n(s.fixedExpenseShare)
  return [
    { key: 'sales', short: 'Sales', label: 'Sales', value: n(s.salesAmount), kind: 'total' },
    { key: 'gst', short: 'GST', label: 'Output GST', value: -n(s.outputGst), kind: 'cost' },
    { key: 'fees', short: 'Fees', label: 'Marketplace fees & deductions', value: -fees, kind: 'cost' },
    { key: 'credits', short: 'Credits', label: 'Tax credits (TCS/TDS)', value: credits, kind: 'gain' },
    { key: 'ads', short: 'Ads', label: 'Ads', value: -n(s.ads), kind: 'cost' },
    { key: 'cost', short: 'Cost', label: 'Product cost', value: -n(s.productCost), kind: 'cost' },
    { key: 'returns', short: 'Returns', label: 'Return loss', value: -n(s.returnLoss), kind: 'cost' },
    { key: 'expenses', short: 'Expenses', label: 'Expenses', value: -expenses, kind: 'cost' },
    { key: 'profit', short: 'Profit', label: 'Net profit', value: n(s.profit), kind: 'total' },
  ]
}

/** Points for the trend chart, oldest first (sales, ads, profit, net revenue and margin of each month). reports is { 'YYYY-MM': report }; only months with data are used. */
export function trendPoints(reports, months) {
  return months
    .filter((m) => hasData(reports[m]))
    .map((m) => {
      const s = reports[m].summary
      return { month: m, profit: n(s.profit), revenue: netRevenue(s), margin: netMargin(s), sales: n(s.salesAmount), ads: n(s.ads) }
    })
}

/** The month before 'YYYY-MM' as 'YYYY-MM'. */
export function prevMonthOf(ym) {
  const [y, m] = ym.split('-').map(Number)
  const d = new Date(y, m - 2, 1)
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`
}
