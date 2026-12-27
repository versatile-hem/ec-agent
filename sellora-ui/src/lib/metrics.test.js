import { describe, expect, it } from 'vitest'
import {
  adsAboveContribution, adsPctOfSales, avgSellingPrice, change, contribution, customerReturnRate, feesAmount, feesPct,
  hasData, needsActionItems, netMargin, netRevenue, parseMappedTo, pnlLines, prevMonthOf, productRevenue, productsFromListings,
  productsMissingCost, returnRate, rtoRate, scopeReport, statusFor, topBottom, topSkuShare, worstStatus,
  financialYear, monthsBetween, periodTotals, rangeMonths, rowTotals, trendSeriesPoints,
} from './metrics'
import { moneyCompact } from '../format'

const summary = { dispatchedUnits: 100, returnedUnits: 12, netUnits: 88, salesAmount: 1180, settlement: 800, ads: 100, outputGst: 180, productCost: 300, returnLoss: 0, perUnitExpenses: 10, fixedExpenseShare: 20, profit: 190 }
const L = (o) => ({ channel: 'FLIPKART', channelSku: 'A', mappedTo: '', mappingSource: 'MAPPED', dispatchedUnits: 10, rtoUnits: 1, customerReturnUnits: 1, netUnits: 8, salesAmount: 118, settlement: 80, taxCredits: 0, ads: 5, outputGst: 18, productCost: 30, returnLoss: 0, perUnitExpenses: 1, fixedExpenseShare: 2, profit: 24, issues: [], ...o })

describe('headline figures', () => {
  it('net revenue takes the GST out of sales', () => expect(netRevenue(summary)).toBe(1000))
  it('net margin is profit over net revenue, in percent', () => expect(netMargin(summary)).toBeCloseTo(19, 5))
  it('return rate is returned over dispatched', () => expect(returnRate(summary)).toBeCloseTo(12, 5))
  it('ads as a percent of sales', () => expect(adsPctOfSales(summary)).toBeCloseTo((100 / 1180) * 100, 5))
  it('average selling price is sales over net units', () => expect(avgSellingPrice(summary)).toBeCloseTo(1180 / 88, 5))
  it('returns null, not 0 or NaN, when a ratio cannot be worked out', () => {
    const empty = { ...summary, salesAmount: 0, dispatchedUnits: 0, netUnits: 0, outputGst: 0 }
    expect(netMargin(empty)).toBeNull()
    expect(returnRate(empty)).toBeNull()
    expect(adsPctOfSales(empty)).toBeNull()
    expect(avgSellingPrice(empty)).toBeNull()
    expect(netMargin(null)).toBeNull()
  })
  it('RTO and customer returns are separate rates from the listings', () => {
    const rows = [L({ dispatchedUnits: 10, rtoUnits: 2, customerReturnUnits: 1 }), L({ channelSku: 'B', dispatchedUnits: 10, rtoUnits: 0, customerReturnUnits: 3 })]
    expect(rtoRate(rows)).toBeCloseTo(10, 5)
    expect(customerReturnRate(rows)).toBeCloseTo(20, 5)
    expect(rtoRate([])).toBeNull()
  })
  it('fees and deductions: (sales - settlement + tax credits) / sales', () => {
    expect(feesAmount(summary, 20)).toBe(1180 - 800 + 20)
    expect(feesPct(summary, 20)).toBeCloseTo(((1180 - 800 + 20) / 1180) * 100, 5)
  })
})

describe('contribution and ads', () => {
  it('contribution is settlement - GST - cost - returns - per-unit expenses (before ads and fixed costs)', () => {
    expect(contribution(L({}))).toBe(80 - 18 - 30 - 0 - 1)
  })
  it('flags a listing whose ads are above its contribution', () => {
    expect(adsAboveContribution(L({ ads: 40 }))).toBe(true) // contribution 31
    expect(adsAboveContribution(L({ ads: 31 }))).toBe(false) // equal is not above
    expect(adsAboveContribution(L({ ads: 5 }))).toBe(false)
  })
  it('does not flag a listing with no ads, even if its contribution is negative', () => {
    expect(adsAboveContribution(L({ ads: 0, settlement: 10 }))).toBe(false)
  })
})

describe('month on month', () => {
  it('percent change and whether it is good', () => {
    const c = change(120, 100, { goodWhen: 'up' })
    expect(c.delta).toBeCloseTo(20, 5)
    expect(c.direction).toBe('up')
    expect(c.good).toBe(true)
  })
  it('a rise in returns is bad', () => expect(change(14, 10, { mode: 'pts', goodWhen: 'down' })).toMatchObject({ direction: 'up', good: false, delta: 4 }))
  it('a fall in returns is good', () => expect(change(8, 10, { mode: 'pts', goodWhen: 'down' }).good).toBe(true))
  it('is null when there is nothing to compare with', () => {
    expect(change(5, null)).toBeNull()
    expect(change(null, 5)).toBeNull()
    expect(change(5, 0, { mode: 'pct' })).toBeNull()
  })
  it('a negative previous value uses its size, so a smaller loss is an improvement', () => {
    const c = change(-50, -100, { goodWhen: 'up' })
    expect(c.delta).toBeCloseTo(50, 5)
    expect(c.good).toBe(true)
  })
  it('no change is neither good nor bad', () => expect(change(10, 10).good).toBeNull())
  it('finds the previous month, across a year end', () => {
    expect(prevMonthOf('2026-11')).toBe('2026-10')
    expect(prevMonthOf('2027-01')).toBe('2026-12')
  })
})

describe('status dots', () => {
  const returns = { amber: 10, red: 15, higherIsWorse: true }
  const margin = { amber: 12, red: 5, higherIsWorse: false }
  it('returns: below 10 green, 10-15 amber, 15 and over red', () => {
    expect(statusFor(9.9, returns)).toBe('green')
    expect(statusFor(10, returns)).toBe('amber')
    expect(statusFor(15, returns)).toBe('red')
  })
  it('margin: below 5 red, below 12 amber, else green', () => {
    expect(statusFor(4.9, margin)).toBe('red')
    expect(statusFor(5, margin)).toBe('amber')
    expect(statusFor(12, margin)).toBe('green')
  })
  it('is na without a value', () => expect(statusFor(null, returns)).toBe('na'))
  it('the worst status wins', () => {
    expect(worstStatus(['green', 'amber', 'na'])).toBe('amber')
    expect(worstStatus(['green', 'red', 'amber'])).toBe('red')
    expect(worstStatus([])).toBe('na')
  })
})

describe('products', () => {
  it('parses the mappedTo text, including combos', () => {
    expect(parseMappedTo('EK_EBOOK x1')).toEqual([{ sku: 'EK_EBOOK', qty: 1 }])
    expect(parseMappedTo('A x2 + B x1.5')).toEqual([{ sku: 'A', qty: 2 }, { sku: 'B', qty: 1.5 }])
    expect(parseMappedTo('')).toEqual([])
  })
  const listings = [
    L({ channelSku: '1', mappedTo: 'P1 x1', salesAmount: 590, outputGst: 90, netUnits: 5 }),
    L({ channelSku: '2', mappedTo: 'P2 x1', salesAmount: 236, outputGst: 36, netUnits: 2 }),
    L({ channelSku: '3', mappedTo: '', mappingSource: 'UNMAPPED', salesAmount: 118, outputGst: 0 }),
    L({ channelSku: '4', mappedTo: 'P1 x1 + P2 x1', salesAmount: 236, outputGst: 36, netUnits: 1 }),
  ]
  it('a combo listing is shared between its products by quantity', () => {
    const rev = productRevenue(listings)
    expect(rev.get('P1').revenue).toBeCloseTo(500 + 100, 5)
    expect(rev.get('P2').revenue).toBeCloseTo(200 + 100, 5)
  })
  it('top product share is its revenue over total net revenue (unmapped lowers it)', () => {
    const top = topSkuShare({ summary: { salesAmount: 1180, outputGst: 180 }, listings })
    expect(top.sku).toBe('P1')
    expect(top.share).toBeCloseTo(60, 5)
    expect(topSkuShare({ summary: { salesAmount: 0, outputGst: 0 }, listings })).toBeNull()
  })
  it('builds product rows from listings, skipping unmapped ones', () => {
    const rows = productsFromListings(listings)
    expect(rows.map((r) => r.itemSku).sort()).toEqual(['P1 x1', 'P1 x1 + P2 x1', 'P2 x1'])
    expect(rows.find((r) => r.itemSku === 'P1 x1').profitPerUnit).toBeCloseTo(24 / 5, 5)
  })
  it('best and worst lists never share a product', () => {
    const ps = [10, 9, 8, 7, 6, 5, 4, 3, 2, 1].map((profit, i) => ({ itemSku: `S${i}`, unitsSold: 1, profit }))
    const { best, worst } = topBottom(ps, 5)
    expect(best.map((p) => p.profit)).toEqual([10, 9, 8, 7, 6])
    expect(worst.map((p) => p.profit)).toEqual([1, 2, 3, 4, 5])
    const few = topBottom(ps.slice(0, 3), 5)
    expect(few.best).toHaveLength(3)
    expect(few.worst).toHaveLength(0)
  })
})

describe('channel filter', () => {
  const report = {
    summary: { ...summary, listingsUnmapped: 3, fixedExpensesTotal: 500 },
    byChannel: { FLIPKART: { ...summary, salesAmount: 800 }, MEESHO: { ...summary, salesAmount: 380 } },
    listings: [L({ channel: 'FLIPKART', channelSku: 'F1', mappingSource: 'UNMAPPED', issues: ['x'] }), L({ channel: 'MEESHO', channelSku: 'M1' })],
    products: [{ itemSku: 'all' }], needsAttention: [{ channel: 'MEESHO', channelSku: 'M1' }], uploads: [{ channel: 'FLIPKART' }, { channel: 'MEESHO' }],
  }
  it('ALL returns the report as it is', () => expect(scopeReport(report, 'ALL')).toBe(report))
  it('narrows summary, listings and uploads to the channel', () => {
    const s = scopeReport(report, 'MEESHO')
    expect(s.summary.salesAmount).toBe(380)
    expect(s.summary.fixedExpensesTotal).toBe(500)
    expect(s.listings.map((l) => l.channelSku)).toEqual(['M1'])
    expect(s.summary.listingsUnmapped).toBe(0)
    expect(s.uploads).toHaveLength(1)
    expect(scopeReport(report, 'FLIPKART').summary.listingsUnmapped).toBe(1)
  })
  it('a month without uploads has no data', () => {
    expect(hasData({ uploads: [], summary: { dispatchedUnits: 0 } })).toBe(false)
    expect(hasData({ uploads: [{}], summary: {} })).toBe(true)
    expect(hasData(null)).toBe(false)
  })
})

describe('needs action', () => {
  const report = {
    listings: [
      L({ channelSku: 'ADS', ads: 100, profit: -80 }), // contribution 31, ads over by 69; loss 80
      L({ channelSku: 'OK', ads: 1, profit: 50 }),
      L({ channelSku: 'NOMAP', mappingSource: 'UNMAPPED', settlement: 900, profit: 900, ads: 0, issues: ['Not mapped to an EarendelKids SKU - product cost not counted'] }),
      L({ channelSku: 'NOCOST', settlement: 40, profit: 10, ads: 0, issues: ['No cost price for EK_X in 2026-11'] }),
    ],
    needsAttention: [{ channel: 'FLIPKART', channelSku: 'NOMAP', profit: 900, issues: ['Not mapped to an EarendelKids SKU - product cost not counted'] }],
  }
  it('lists each listing once, biggest rupee impact first', () => {
    const items = needsActionItems(report)
    expect(items.map((i) => i.channelSku)).toEqual(['NOMAP', 'ADS', 'NOCOST'])
    expect(items[1].impact).toBe(80)
    expect(items[1].kinds).toEqual(expect.arrayContaining(['ads', 'loss']))
    expect(items[0].kinds).toEqual(['unmapped'])
  })
  it('finds the products with no cost price', () => expect(productsMissingCost(report)).toEqual(['EK_X']))
  it('is empty for no report', () => expect(needsActionItems(null)).toEqual([]))
})

describe('P&L lines', () => {
  it('the lines add up to the profit', () => {
    const credits = 20
    const s = { ...summary, settlement: 800, profit: 800 - 100 - 180 - 300 - 0 - 10 - 20 }
    const lines = pnlLines(s, [L({ taxCredits: credits })])
    const total = lines.filter((l) => l.kind !== 'total').reduce((t, l) => t + l.value, lines[0].value)
    expect(total).toBeCloseTo(s.profit, 5)
    expect(lines.at(-1).value).toBe(s.profit)
  })
  it('shows the final settlement payout: sales less fees less ads', () => {
    const s = { ...summary, settlement: 800, salesAmount: 1000, profit: 0 }
    const lines = pnlLines(s, [L({ taxCredits: 20 })])
    const byKey = Object.fromEntries(lines.map((l) => [l.key, l]))
    expect(byKey.settlement.kind).toBe('total')
    expect(byKey.settlement.label).toBe('Final Settlement Payout')
    expect(byKey.settlement.value).toBe(byKey.sales.value + byKey.fees.value + byKey.ads.value)
    expect(lines.map((l) => l.key).slice(0, 4)).toEqual(['sales', 'fees', 'ads', 'settlement'])
    expect(lines.map((l) => l.key)).toEqual(['sales', 'fees', 'ads', 'settlement', 'credits', 'gst', 'cost', 'returns', 'expenses', 'profit'])
  })
})

describe('compact rupees', () => {
  it('uses lakh and crore', () => {
    expect(moneyCompact(460123)).toBe('₹4.6L')
    expect(moneyCompact(23000000)).toBe('₹2.3Cr')
    expect(moneyCompact(12500)).toBe('₹12.5K')
    expect(moneyCompact(950)).toBe('₹950')
    expect(moneyCompact(-460123)).toBe('-₹4.6L')
    expect(moneyCompact(null)).toBe('–')
  })
})

describe('financial year and trend ranges', () => {
  it('a financial year runs April to March and is named by its two years', () => {
    expect(financialYear('2026-11')).toEqual({ start: '2026-04', end: '2027-03', label: 'FY 26-27' })
    expect(financialYear('2027-03')).toEqual({ start: '2026-04', end: '2027-03', label: 'FY 26-27' })
    expect(financialYear('2027-04').label).toBe('FY 27-28')
    expect(financialYear('2026-04').start).toBe('2026-04')
  })
  it('lists months across a year end', () => {
    expect(monthsBetween('2026-11', '2027-02')).toEqual(['2026-11', '2026-12', '2027-01', '2027-02'])
    expect(monthsBetween('2026-11', '2026-11')).toEqual(['2026-11'])
    expect(monthsBetween('2026-12', '2026-11')).toEqual([])
  })
  it('range months end at the picked month, or cover the whole financial year', () => {
    expect(rangeMonths('6m', '2026-11')).toEqual(['2026-06', '2026-07', '2026-08', '2026-09', '2026-10', '2026-11'])
    expect(rangeMonths('6m', '2027-02')).toEqual(['2026-09', '2026-10', '2026-11', '2026-12', '2027-01', '2027-02'])
    expect(rangeMonths('12m', '2026-11')).toHaveLength(12)
    expect(rangeMonths('12m', '2026-11')[0]).toBe('2025-12')
    expect(rangeMonths('fy', '2026-11')).toHaveLength(12)
    expect(rangeMonths('fy', '2026-11')[0]).toBe('2026-04')
    expect(rangeMonths('fy', '2026-11').at(-1)).toBe('2027-03')
  })
  const rows = [
    { month: '2026-10', summary: { salesAmount: 1000, outputGst: 150, ads: 50, profit: 100, netUnits: 10 }, byChannel: { FLIPKART: { salesAmount: 600, outputGst: 90, ads: 30, profit: 70, netUnits: 6 } } },
    { month: '2026-11', summary: { salesAmount: 2000, outputGst: 300, ads: 150, profit: -40, netUnits: 20 }, byChannel: { MEESHO: { salesAmount: 2000, outputGst: 300, ads: 150, profit: -40, netUnits: 20 } } },
  ]
  it('a month without a report is a gap, not a zero', () => {
    const pts = trendSeriesPoints(rows, ['2026-09', '2026-10', '2026-11'], 'ALL')
    expect(pts[0].values).toEqual({ sales: null, profit: null, ads: null })
    expect(pts[1].values).toEqual({ sales: 1000, profit: 100, ads: 50 })
    expect(pts[2].values.profit).toBe(-40)
  })
  it('a channel filter picks that channel, and a channel with no lines counts as zero', () => {
    const pts = trendSeriesPoints(rows, ['2026-10', '2026-11'], 'FLIPKART')
    expect(pts[0].values.sales).toBe(600)
    expect(pts[1].values).toEqual({ sales: 0, profit: 0, ads: 0 })
    expect(rowTotals(rows[0], 'ALL').salesAmount).toBe(1000)
  })
  it('period totals add up only the months that have a report and say how many', () => {
    const t = periodTotals(rows, '2026-04', '2026-11', 'ALL')
    expect(t.salesAmount).toBe(3000)
    expect(t.profit).toBe(60)
    expect(t.ads).toBe(200)
    expect(t.netUnits).toBe(30)
    expect(t.months).toBe(2)
    expect(t.expected).toBe(8)
    expect(netMargin(t)).toBeCloseTo((60 / (3000 - 450)) * 100, 5)
  })
  it('period totals ignore months outside the range', () => {
    expect(periodTotals(rows, '2026-11', '2026-11', 'ALL').salesAmount).toBe(2000)
    expect(periodTotals(rows, '2027-01', '2027-03', 'ALL')).toMatchObject({ salesAmount: 0, months: 0, expected: 3 })
  })
})
