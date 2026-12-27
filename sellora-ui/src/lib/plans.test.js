import { describe, expect, it } from 'vitest'
import { addMonths, describePlan, nextPaidUntil, priceWithGst } from './plans'

describe('plan sums', () => {
  it('adds GST to the monthly price', () => {
    expect(priceWithGst(1999, 18)).toBe(2358.82)
    expect(priceWithGst()).toBe(2358.82)
    expect(priceWithGst(1000, 0)).toBe(1000)
  })
  it('a month later never spills into the next month', () => {
    expect(addMonths('2027-01-31T12:00:00', 1).toDateString()).toBe(new Date('2027-02-28T12:00:00').toDateString())
    expect(addMonths('2026-12-15T12:00:00', 1).getMonth()).toBe(0)
    expect(addMonths('2026-12-15T12:00:00', 1).getFullYear()).toBe(2027)
  })
  it('extends from the end of a running period, or from today when it already ran out', () => {
    const now = new Date('2026-12-15T10:00:00')
    expect(nextPaidUntil('2027-01-10T10:00:00', now, 1).toDateString()).toBe(new Date('2027-02-10T10:00:00').toDateString())
    expect(nextPaidUntil('2026-11-01T10:00:00', now, 1).toDateString()).toBe(new Date('2027-01-15T10:00:00').toDateString())
    expect(nextPaidUntil(null, now, 2).toDateString()).toBe(new Date('2027-02-15T10:00:00').toDateString())
  })
})

describe('plan wording', () => {
  const trial = { plan: 'TRIAL', status: 'TRIALING', daysLeft: 12, trialEndsAt: '2026-12-27T10:00:00Z' }
  it('a running trial is about order and label automation, and says reports are free', () => {
    const d = describePlan(trial)
    expect(d.tone).toBe('info')
    expect(d.banner).toBe('Order and label automation is free for 12 days more. Your profit reports are always free.')
    expect(d.detail).toMatch(/profit calculator is free forever/)
    expect(describePlan({ ...trial, daysLeft: 1 })).toMatchObject({ tone: 'warn', banner: 'Order and label automation is free for 1 day more. Your profit reports are always free.' })
  })
  it('an ended trial is just the free plan: no warning, no banner, the calculator still works', () => {
    const d = describePlan({ plan: 'TRIAL', status: 'EXPIRED', trialEndsAt: '2026-12-01T10:00:00Z' })
    expect(d.name).toBe('Free')
    expect(d.tone).toBe('info')
    expect(d.banner).toBeNull()
    expect(d.detail).toMatch(/profit calculator stays free/)
  })
  it('pro is quiet until the last five days, and a gentle warning once it ended', () => {
    expect(describePlan({ plan: 'PRO', status: 'ACTIVE', daysLeft: 20, paidUntil: '2027-01-10T10:00:00Z' }).banner).toBeNull()
    expect(describePlan({ plan: 'PRO', status: 'ACTIVE', daysLeft: 3, paidUntil: '2027-01-10T10:00:00Z' })).toMatchObject({ tone: 'warn' })
    const ended = describePlan({ plan: 'PRO', status: 'EXPIRED', paidUntil: '2026-12-01T10:00:00Z' })
    expect(ended.tone).toBe('warn')
    expect(ended.banner).toMatch(/profit reports stay free/)
  })
  it('staff and a running enterprise contract never show a banner', () => {
    expect(describePlan({ plan: 'STAFF', status: 'ACTIVE' }).banner).toBeNull()
    expect(describePlan({ plan: 'ENTERPRISE', status: 'ACTIVE', paidUntil: null }).banner).toBeNull()
    expect(describePlan({ plan: 'ENTERPRISE', status: 'EXPIRED', paidUntil: '2026-12-01T10:00:00Z' }).tone).toBe('warn')
  })
  it('nothing loaded yet', () => expect(describePlan(null)).toBeNull())
})
