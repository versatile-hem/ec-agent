import { describe, expect, it } from 'vitest'
import { agentIsOnline, canTurnOn, dispatchByText, firstOpenStep, setupSteps, summarize, testRunDay } from './labelStatus'

const full = { connected: true, locationId: 'LOC1', defLength: 20, defBreadth: 15, defHeight: 5, defWeightKg: 0.4, defGst: 12, testPrintOk: true, enabled: false }

describe('summarize', () => {
  it('adds up what needs attention and what is done', () => {
    const s = summarize({ WOULD_PACK: 3, NEEDS_INFO: 1, HELD: 2, LABEL_READY: 4, PRINTING: 1, PRINTED: 5, DISPATCHED: 7, FAILED: 1 })
    expect(s).toEqual({ newOrders: 12, wouldPack: 3, labelsReady: 5, printed: 12, needsYou: 4 })
  })
  it('copes with no data', () => {
    expect(summarize().newOrders).toBe(0)
  })
})

describe('testRunDay', () => {
  it('counts days from the start', () => {
    const now = new Date('2026-12-10T12:00:00Z').getTime()
    expect(testRunDay('2026-12-10T08:00:00Z', now)).toBe(1)
    expect(testRunDay('2026-12-09T08:00:00Z', now)).toBe(2)
    expect(testRunDay(null, now)).toBeNull()
  })
})

describe('setup steps', () => {
  it('marks each step from the settings', () => {
    expect(setupSteps(null).every((s) => !s.done)).toBe(true)
    const steps = setupSteps(full, [{ id: 1 }])
    expect(steps.map((s) => s.done)).toEqual([true, true, true, false])
  })
  it('needs a pickup location to finish step 1, and a confirmed test print for step 3', () => {
    expect(setupSteps({ ...full, locationId: null }, [{}])[0].done).toBe(false)
    expect(setupSteps({ ...full, testPrintOk: false }, [{}])[2].done).toBe(false)
  })
  it('opens at the first unfinished step', () => {
    expect(firstOpenStep(null, [])).toBe(1)
    expect(firstOpenStep({ ...full, defGst: null }, [])).toBe(2)
    expect(firstOpenStep(full, [])).toBe(3)
    expect(firstOpenStep(full, [{}])).toBe(4)
  })
})

describe('canTurnOn', () => {
  it('lets the safe test run start once Flipkart is connected', () => {
    expect(canTurnOn({ connected: true }, [], 'TEST').ok).toBe(true)
    expect(canTurnOn({ connected: false }, [], 'TEST').ok).toBe(false)
  })
  it('explains what is missing before real packing', () => {
    expect(canTurnOn({ connected: true }, [], 'ASSISTED').why).toMatch(/pickup/i)
    expect(canTurnOn({ connected: true, locationId: 'L' }, [], 'ASSISTED').why).toMatch(/box size/i)
    expect(canTurnOn({ ...full }, [], 'FULL').why).toMatch(/print app/i)
    expect(canTurnOn({ ...full }, [{}], 'FULL').ok).toBe(true)
  })
})

describe('dispatchByText', () => {
  const now = new Date(2026, 11, 18, 10, 0)
  it('says today, tomorrow, overdue or the date', () => {
    expect(dispatchByText(new Date(2026, 11, 18, 18, 0).toISOString(), now)).toMatch(/^Today, 6 PM$/)
    expect(dispatchByText(new Date(2026, 11, 19, 18, 0).toISOString(), now)).toMatch(/^Tomorrow/)
    expect(dispatchByText(new Date(2026, 11, 17, 18, 0).toISOString(), now)).toMatch(/^Overdue/)
    expect(dispatchByText(new Date(2026, 11, 22, 18, 0).toISOString(), now)).toMatch(/22 Dec/)
    expect(dispatchByText(null, now)).toBe('–')
    expect(dispatchByText('nonsense', now)).toBe('–')
  })
})

describe('agentIsOnline', () => {
  it('is true when any print app is online', () => {
    expect(agentIsOnline([{ online: false }, { online: true }])).toBe(true)
    expect(agentIsOnline([])).toBe(false)
  })
})
