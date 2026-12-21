import { describe, expect, it } from 'vitest'
import { hasData, pnlLines, scopeReport } from '../lib/metrics'
import { sampleMonths, sampleReport, sampleTrendRows } from './sampleData'

const sum = (rows, k) => rows.reduce((t, r) => t + r[k], 0)

describe('sample data', () => {
  const [m0, m1] = sampleMonths()
  const r = sampleReport(m0)

  it('has two months, newest first, and nothing for any other month', () => {
    expect(sampleMonths()).toHaveLength(2)
    expect(m0 > m1).toBe(true)
    expect(hasData(sampleReport(m0))).toBe(true)
    expect(hasData(sampleReport(m1))).toBe(true)
    expect(hasData(sampleReport('2000-01'))).toBe(false)
  })
  it('every total is worked out from the listings', () => {
    for (const k of ['salesAmount', 'settlement', 'ads', 'outputGst', 'productCost', 'returnLoss', 'profit', 'netUnits']) {
      expect(r.summary[k]).toBeCloseTo(sum(r.listings, k), 1)
      expect(sum(Object.values(r.byChannel), k)).toBeCloseTo(r.summary[k], 1)
    }
  })
  it('profit is what is left after every cost, and products add up to the same profit', () => {
    const s = r.summary
    expect(s.profit).toBeCloseTo(s.settlement - s.outputGst - s.productCost - s.returnLoss - s.perUnitExpenses - s.ads - s.fixedExpenseShare, 1)
    expect(sum(r.products, 'profit')).toBeCloseTo(s.profit, 1)
    expect(sum(r.products, 'unitsSold')).toBe(s.netUnits)
  })
  it('the P&L lines add up to the profit', () => {
    const lines = pnlLines(r.summary, r.listings)
    const total = lines.filter((l) => l.kind !== 'total').reduce((t, l) => t + l.value, lines[0].value)
    expect(total).toBeCloseTo(r.summary.profit, 0)
  })
  it('shows both a profit and a loss so every screen has something to say', () => {
    expect(r.listings.some((l) => l.profit > 0)).toBe(true)
    expect(r.listings.some((l) => l.profit < 0)).toBe(true)
    expect(r.needsAttention.length).toBeGreaterThan(0)
    expect(r.summary.expenseBreakup['Packing staff'] + r.summary.expenseBreakup['Rent and electricity']).toBeCloseTo(r.summary.fixedExpensesTotal, 1)
  })
  it('narrows to one channel like a real report', () => {
    const f = scopeReport(r, 'FLIPKART')
    expect(f.listings.every((l) => l.channel === 'FLIPKART')).toBe(true)
    expect(f.summary.salesAmount).toBeCloseTo(r.byChannel.FLIPKART.salesAmount, 1)
  })
  it('the older month is smaller, and the trend only returns months inside the range', () => {
    expect(sampleReport(m1).summary.salesAmount).toBeLessThan(r.summary.salesAmount)
    expect(sampleTrendRows(m1, m0).map((x) => x.month)).toEqual([m1, m0])
    expect(sampleTrendRows(m0, m0)).toHaveLength(1)
    expect(sampleTrendRows('2000-01', '2000-12')).toEqual([])
  })
})
