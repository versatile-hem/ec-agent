import { describe, expect, it } from 'vitest'
import { boardHeadline, boardRows, boardTotal, groupActions, moneyChange } from './metrics'

const row = (month, sales, profit, ads = 0, units = 10) => ({ month, summary: { salesAmount: sales, outputGst: sales * 0.15, profit, ads, netUnits: units, dispatchedUnits: units + 2, returnedUnits: 2 }, byChannel: {} })

describe('moneyChange', () => {
  it('uses the rupee change when a percentage would mislead', () => {
    const c = moneyChange(-62523, 19217) // profit turning into a loss
    expect(c.asAmount).toBe(true)
    expect(c.direction).toBe('down')
    expect(c.amount).toBeCloseTo(-81740, 0)
  })
  it('uses a percentage for a normal move on a positive base', () => {
    const c = moneyChange(120, 100)
    expect(c.asAmount).toBe(false)
    expect(c.pct).toBeCloseTo(20, 5)
    expect(c.good).toBe(true)
  })
  it('an ad-spend rise is bad, and a missing side gives nothing', () => {
    expect(moneyChange(150, 100, { goodWhen: 'down' }).good).toBe(false)
    expect(moneyChange(null, 100)).toBeNull()
  })
})

describe('boardRows', () => {
  const rows = boardRows([row('2026-10', 1000, 100), row('2026-11', 800, -50)], ['2026-09', '2026-10', '2026-11'], 'ALL')
  it('leaves a month without a report empty instead of zero', () => {
    expect(rows[0].has).toBe(false)
    expect(rows[1].has).toBe(true)
  })
  it('compares each month with the one before that has data, and the first has nothing to compare', () => {
    expect(rows[1].d).toBeNull()
    expect(rows[2].d.profit.direction).toBe('down')
    expect(rows[2].prev.month).toBe('2026-10')
  })
  it('totals only the months that have a report', () => {
    const t = boardTotal(rows)
    expect(t.months).toBe(2)
    expect(t.sales).toBe(1800)
    expect(t.profit).toBe(50)
    expect(boardTotal([{ month: 'x', has: false }])).toBeNull()
  })
})

describe('groupActions', () => {
  const items = [
    { kinds: ['ads', 'loss'], impact: 500 },
    { kinds: ['ads'], impact: 300 },
    { kinds: ['unmapped'], impact: 5000 },
  ]
  it('groups by problem, biggest rupee impact first, with a place to fix each', () => {
    const g = groupActions(items)
    expect(g.map((x) => x.kind)).toEqual(['unmapped', 'ads', 'loss'])
    expect(g.find((x) => x.kind === 'ads')).toMatchObject({ count: 2, impact: 800, to: '/app/marketing/check' })
  })
  it('drops problems that do not exist', () => {
    expect(groupActions([{ kinds: ['cost'], impact: 1 }]).map((x) => x.kind)).toEqual(['cost'])
    expect(groupActions([])).toEqual([])
  })
})

describe('boardHeadline', () => {
  const s = { salesAmount: 1000, outputGst: 150, profit: -62523, ads: 100, netUnits: 10 }
  const ps = { salesAmount: 1500, outputGst: 225, profit: 19217, ads: 100, netUnits: 15 }
  it('says it plainly when the month lost money and what moved', () => {
    const h = boardHeadline({ s, ps, top: { sku: 'EK_EBOOK', share: 91.4 }, products: [{ itemSku: 'EK_EBOOK', profit: -73100 }], groups: [{ kind: 'ads', count: 58, impact: 90000 }], complete: false })
    expect(h).toHaveLength(3)
    expect(h[0].tone).toBe('bad')
    expect(h[0].text).toContain('net loss of ₹62,523')
    expect(h[0].text).toContain('down ₹81,740')
    expect(h[1].text).toContain('EK_EBOOK is 91% of units sold and it lost ₹73,100')
    expect(h[2].text).toContain('58 listings spend more on ads')
  })
  it('says nothing when there is no report', () => {
    expect(boardHeadline({ s: null })).toEqual([])
  })
})
