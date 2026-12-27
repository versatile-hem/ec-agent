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

/** Tax credits of a column: its listings' credits plus any the marketplace report gives only for the whole channel. */
export const taxCreditsTotal = (listings, s) => sum(listings, 'taxCredits') + n(s?.taxCreditsUnallocated)

/** "Marketplace fees & deductions" as a share of sales: (sales - settlement + tax credits) / sales. */
export const feesPct = (s, taxCredits) => (s ? ratio(n(s.salesAmount) - n(s.settlement) + n(taxCredits), s.salesAmount) : null)

/** The amount of "Marketplace fees & deductions" in rupees, same formula as feesPct. */
export const feesAmount = (s, taxCredits) => (s ? n(s.salesAmount) - n(s.settlement) + n(taxCredits) : null)

/** The marketplace fees a listing carries, in rupees: sales less settlement (credits are shown on their own line). */
export const listingFees = (l) => n(l.salesAmount) - n(l.settlement) + n(l.taxCredits)

/** What the marketplace really pays out after its fees AND the ads it took from the payout, before tax credits. */
export const payoutAfterAds = (salesAmount, fees, ads) => n(salesAmount) - n(fees) - n(ads)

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
  const credits = taxCreditsTotal(listings, s)
  const fees = feesAmount(s, credits)
  const expenses = n(s.perUnitExpenses) + n(s.fixedExpenseShare)
  return [
    { key: 'sales', short: 'Sales', label: 'Sales', value: n(s.salesAmount), kind: 'total' },
    { key: 'fees', short: 'Fees', label: 'Marketplace fees & deductions', value: -fees, kind: 'cost' },
    { key: 'ads', short: 'Ads', label: 'Ads', value: -n(s.ads), kind: 'cost' },
    // what the marketplace pays out once its fees and the ads it took are gone, before tax credits and your own costs
    { key: 'settlement', short: 'Payout', label: 'Final Settlement Payout', value: payoutAfterAds(s.salesAmount, fees, s.ads), kind: 'total' },
    { key: 'credits', short: 'Credits', label: 'Tax credits (GST, TCS, TDS)', value: credits, kind: 'gain' },
    { key: 'gst', short: 'GST', label: 'Output GST', value: -n(s.outputGst), kind: 'cost' },
    { key: 'cost', short: 'Cost', label: 'Product cost', value: -n(s.productCost), kind: 'cost' },
    { key: 'returns', short: 'Returns', label: 'Return loss', value: -n(s.returnLoss), kind: 'cost' },
    { key: 'expenses', short: 'Expenses', label: 'Expenses', value: -expenses, kind: 'cost' },
    { key: 'profit', short: 'Profit', label: 'Net profit', value: n(s.profit), kind: 'total' },
  ]
}

const ym = (y, m) => `${y}-${String(m).padStart(2, '0')}`

/** Months from a to b inclusive as 'YYYY-MM', oldest first. */
export function monthsBetween(a, b) {
  const out = []
  let [y, m] = a.split('-').map(Number)
  const [ey, em] = b.split('-').map(Number)
  while (y < ey || (y === ey && m <= em)) {
    out.push(ym(y, m))
    m += 1
    if (m > 12) {
      m = 1
      y += 1
    }
  }
  return out
}

/** The Indian financial year (April to March) that holds a month: { start: '2026-04', end: '2027-03', label: 'FY 26-27' }. */
export function financialYear(month) {
  const [y, m] = month.split('-').map(Number)
  const startYear = m >= 4 ? y : y - 1
  return { start: ym(startYear, 4), end: ym(startYear + 1, 3), label: `FY ${String(startYear).slice(2)}-${String(startYear + 1).slice(2)}` }
}

export const RANGES = ['6m', 'fy', '12m']

/** The months a trend range covers: '6m' and '12m' end at `month`; 'fy' is the whole financial year that holds it. */
export function rangeMonths(range, month) {
  if (range === 'fy') {
    const f = financialYear(month)
    return monthsBetween(f.start, f.end)
  }
  const count = range === '12m' ? 12 : 6
  let [y, m] = month.split('-').map(Number)
  m -= count - 1
  while (m < 1) {
    m += 12
    y -= 1
  }
  return monthsBetween(ym(y, m), month)
}

/** A trend row's totals for one channel. 'ALL' is the whole month; a channel with no lines that month counts as zero. */
export const rowTotals = (row, channel) => (!channel || channel === 'ALL' ? row.summary : row.byChannel?.[channel] || ZERO)

/**
 * One chart point per month. rows come from GET /api/pnl/trend (only months with a report).
 * A month with no report gets null values, so the chart leaves a gap and never draws a made-up zero.
 */
export function trendSeriesPoints(rows, months, channel) {
  const byMonth = new Map((rows || []).map((r) => [r.month, r]))
  return months.map((month) => {
    const row = byMonth.get(month)
    if (!row) return { month, values: { sales: null, profit: null, ads: null } }
    const t = rowTotals(row, channel)
    return { month, values: { sales: n(t.salesAmount), profit: n(t.profit), ads: n(t.ads) } }
  })
}

/** Sums of the months from..to that have a report, plus how many months were counted out of how many there are. */
export function periodTotals(rows, from, to, channel) {
  const used = (rows || []).filter((r) => r.month >= from && r.month <= to).map((r) => rowTotals(r, channel))
  const add = (key) => used.reduce((t, x) => t + n(x[key]), 0)
  return {
    salesAmount: add('salesAmount'), outputGst: add('outputGst'), ads: add('ads'), profit: add('profit'),
    netUnits: add('netUnits'), dispatchedUnits: add('dispatchedUnits'), returnedUnits: add('returnedUnits'),
    months: used.length, expected: monthsBetween(from, to).length,
  }
}

/** The month before 'YYYY-MM' as 'YYYY-MM'. */
export function prevMonthOf(ym) {
  const [y, m] = ym.split('-').map(Number)
  const d = new Date(y, m - 2, 1)
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`
}

// ---------------------------------------------------------------- the board view (Command Center)

/**
 * A change that reads right for money. A percentage against a tiny or negative base is meaningless
 * (profit from ₹19K to −₹62K is not "−425%"), so then the rupee change is shown instead.
 * Returns { amount, pct, direction, good, asAmount }, or null when either side is missing.
 */
export function moneyChange(current, previous, { goodWhen = 'up' } = {}) {
  if (current == null || previous == null) return null
  const amount = current - previous
  const pct = previous !== 0 ? (amount / Math.abs(previous)) * 100 : null
  const direction = Math.abs(amount) < 0.5 ? 'flat' : amount > 0 ? 'up' : 'down'
  const good = direction === 'flat' ? null : direction === goodWhen
  const asAmount = pct == null || previous <= 0 || current < 0 || Math.abs(pct) > 200
  return { amount, pct, direction, good, asAmount }
}

/** The month-by-month table: one row per month with the figures a board looks at, and each month's change on the one before. */
export function boardRows(trendRows, months, channel) {
  const byMonth = new Map((trendRows || []).map((r) => [r.month, r]))
  const rows = months.map((month) => {
    const row = byMonth.get(month)
    if (!row) return { month, has: false }
    const t = rowTotals(row, channel)
    const rev = netRevenue(t)
    return {
      month, has: true, sales: n(t.salesAmount), netRevenue: rev, profit: n(t.profit), margin: ratio(t.profit, rev),
      ads: n(t.ads), adsPct: adsPctOfSales(t), units: n(t.netUnits), returnRate: returnRate(t),
    }
  })
  let last = null
  for (const r of rows) {
    if (!r.has) continue
    r.prev = last
    r.d = last
      ? { sales: moneyChange(r.sales, last.sales), profit: moneyChange(r.profit, last.profit), ads: moneyChange(r.ads, last.ads, { goodWhen: 'down' }), units: moneyChange(r.units, last.units) }
      : null
    last = r
  }
  return rows
}

/** Sums the months of a board table that have a report (the "total" row). */
export function boardTotal(rows) {
  const has = rows.filter((r) => r.has)
  if (!has.length) return null
  const add = (k) => has.reduce((t, r) => t + n(r[k]), 0)
  const rev = add('netRevenue')
  return { months: has.length, sales: add('sales'), netRevenue: rev, profit: add('profit'), margin: ratio(add('profit'), rev), ads: add('ads'), adsPct: ratio(add('ads'), add('sales')), units: add('units') }
}

/** Needs-action items grouped into the few problems they really are, each with its rupee impact and where to fix it. */
export function groupActions(items) {
  const defs = [
    { kind: 'ads', title: 'Ads cost more than they earn', unit: 'listing', to: '/app/marketing/check' },
    { kind: 'loss', title: 'Loss-making listings', unit: 'listing', to: '/app/finance/pnl' },
    { kind: 'unmapped', title: 'Not mapped to a product, so cost is missing', unit: 'listing', to: '/app/catalogue/mapping' },
    { kind: 'cost', title: 'Mapped products without a cost price', unit: 'listing', to: '/app/catalogue/products' },
  ]
  return defs
    .map((d) => {
      const hit = (items || []).filter((it) => (it.kinds || []).includes(d.kind))
      return { ...d, count: hit.length, impact: hit.reduce((t, it) => t + n(it.impact), 0), top: hit[0] || null }
    })
    .filter((g) => g.count > 0)
    .sort((a, b) => b.impact - a.impact)
}

/**
 * Up to three plain sentences for the top of the page: what happened, what moved it, what to watch.
 * Pure text from the numbers, so it can be checked: no guessing, nothing that is not in the report.
 */
export function boardHeadline({ s, ps, top, products, groups, complete }) {
  if (!s) return []
  const out = []
  const rev = netRevenue(s)
  const profit = n(s.profit)
  const mc = ps ? moneyChange(profit, ps.profit) : null
  const rc = ps ? change(rev, netRevenue(ps)) : null
  let line = profit >= 0
    ? `Net profit was ₹${Math.round(profit).toLocaleString('en-IN')} on revenue of ₹${Math.round(rev).toLocaleString('en-IN')}.`
    : `The month made a net loss of ₹${Math.round(-profit).toLocaleString('en-IN')} on revenue of ₹${Math.round(rev).toLocaleString('en-IN')}.`
  if (mc && mc.direction !== 'flat') {
    const move = mc.direction === 'up' ? 'up' : 'down'
    line += ` Profit is ${move} ₹${Math.round(Math.abs(mc.amount)).toLocaleString('en-IN')} on last month`
    line += rc && rc.direction !== 'flat' ? ` and revenue is ${rc.direction} ${Math.abs(rc.delta).toFixed(0)}%.` : '.'
  }
  out.push({ tone: profit >= 0 ? 'good' : 'bad', text: line })

  const worst = (products || []).filter((p) => n(p.profit) < 0).sort((a, b) => n(a.profit) - n(b.profit))[0]
  if (top && top.share >= 50) {
    const loses = (products || []).find((p) => p.itemSku === top.sku && n(p.profit) < 0)
    out.push({
      tone: loses ? 'bad' : 'warn',
      text: `${top.sku} is ${Math.round(top.share)}% of units sold${loses ? ` and it lost ₹${Math.round(-n(loses.profit)).toLocaleString('en-IN')} this month` : ', so one product carries the business'}.`,
    })
  } else if (worst) {
    out.push({ tone: 'warn', text: `${worst.itemSku} is the biggest loser at −₹${Math.round(-n(worst.profit)).toLocaleString('en-IN')}.` })
  }
  const ads = (groups || []).find((g) => g.kind === 'ads')
  if (ads) out.push({ tone: 'warn', text: `${ads.count} listing${ads.count === 1 ? '' : 's'} spend more on ads than they earn, about ₹${Math.round(ads.impact).toLocaleString('en-IN')} too much.` })
  if (complete === false && out.length < 3) out.push({ tone: 'warn', text: 'Some listings are not mapped yet, so profit looks better than it is.' })
  return out.slice(0, 3)
}
