// Plain helpers for the auto-label screens: names and colours of statuses, setup progress, and the rules for turning it on.

export const JOB_STATUS = {
  WOULD_PACK: { label: 'Would pack', tone: 'soft' },
  NEEDS_INFO: { label: 'Needs info', tone: 'warn' },
  HELD: { label: 'Held – pack by hand', tone: 'soft' },
  LABEL_READY: { label: 'Label ready', tone: 'ok' },
  PRINTING: { label: 'Printing', tone: 'soft' },
  PRINTED: { label: 'Printed', tone: 'ok' },
  DISPATCHED: { label: 'Ready to dispatch', tone: 'ok' },
  FAILED: { label: 'Failed, will retry', tone: 'bad' },
}

export const MODES = {
  TEST: { label: 'Test run', blurb: 'Shows what it would pack and print. Changes nothing on Flipkart. Start here and watch it for 2 to 3 days.' },
  ASSISTED: { label: 'Assisted', blurb: 'Packs and prepares the labels. You press “Print all” once or twice a day.' },
  FULL: { label: 'Full auto', blurb: 'Packs, prints and marks ready to dispatch by itself, every few minutes.' },
}

/** Numbers for the tiles, from the counts the server sends ({ STATUS: n }). */
export function summarize(counts = {}) {
  const n = (k) => counts[k] || 0
  return {
    newOrders: n('WOULD_PACK') + n('NEEDS_INFO') + n('HELD') + n('LABEL_READY') + n('PRINTING') + n('FAILED'),
    wouldPack: n('WOULD_PACK'),
    labelsReady: n('LABEL_READY') + n('PRINTING'),
    printed: n('PRINTED') + n('DISPATCHED'),
    needsYou: n('NEEDS_INFO') + n('HELD') + n('FAILED'),
  }
}

/** "Day 2 of 3" for the test run, or null when it has not started. */
export function testRunDay(startedAt, now = Date.now()) {
  if (!startedAt) return null
  const days = Math.floor((now - new Date(startedAt).getTime()) / 86400000) + 1
  return Math.max(1, days)
}

/** The four setup steps and whether each is finished. */
export function setupSteps(s, agents = []) {
  const boxOk = !!(s && s.defLength != null && s.defBreadth != null && s.defHeight != null && s.defWeightKg != null && s.defGst != null)
  return [
    { id: 1, label: 'Connect Flipkart', done: !!(s && s.connected && s.locationId) },
    { id: 2, label: 'Box size & GST', done: boxOk },
    { id: 3, label: 'Printer', done: agents.length > 0 && !!(s && s.testPrintOk) },
    { id: 4, label: 'Mode & rules', done: !!(s && s.enabled) },
  ]
}

export function firstOpenStep(s, agents) {
  const open = setupSteps(s, agents).find((x) => !x.done)
  return open ? open.id : 4
}

/** Can the seller turn on real packing now? Mirrors what the server checks, so the button can explain itself first. */
export function canTurnOn(s, agents, mode) {
  if (!s || !s.connected) return { ok: false, why: 'Connect Flipkart first (step 1).' }
  if (mode === 'TEST') return { ok: true }
  if (!s.locationId) return { ok: false, why: 'Choose the pickup location (step 1).' }
  const steps = setupSteps(s, agents)
  if (!steps[1].done) return { ok: false, why: 'Set a default box size, weight and GST % (step 2).' }
  if (!agents.length) return { ok: false, why: 'Install the print app first (step 3): labels are printed on your computer.' }
  return { ok: true }
}

/** "Today, 6 PM" / "Tomorrow, 6 PM" / "20 Dec, 6 PM" from Flipkart's dispatch-by time. */
export function dispatchByText(iso, now = new Date()) {
  if (!iso) return '–'
  const d = new Date(iso)
  if (Number.isNaN(d.getTime())) return '–'
  const day0 = (x) => new Date(x.getFullYear(), x.getMonth(), x.getDate()).getTime()
  const diff = Math.round((day0(d) - day0(now)) / 86400000)
  const time = d.toLocaleTimeString('en-IN', { hour: 'numeric', minute: d.getMinutes() ? '2-digit' : undefined, hour12: true }).replace(/\s/g, ' ').toUpperCase()
  const dayName = diff === 0 ? 'Today' : diff === 1 ? 'Tomorrow' : diff < 0 ? 'Overdue' : d.toLocaleDateString('en-IN', { day: 'numeric', month: 'short' })
  return `${dayName}, ${time}`
}

export const LABEL_SIZES = [
  { id: '100x150', label: '4 × 6 in (100 × 150 mm)', w: 100, h: 150 },
  { id: '100x100', label: '4 × 4 in (100 × 100 mm)', w: 100, h: 100 },
]

export function agentIsOnline(agents) {
  return agents.some((a) => a.online)
}
