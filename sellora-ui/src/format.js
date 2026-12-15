const inr = new Intl.NumberFormat('en-IN', { maximumFractionDigits: 0 })
const inr2 = new Intl.NumberFormat('en-IN', { minimumFractionDigits: 2, maximumFractionDigits: 2 })

export const money = (v) => (v == null ? '–' : `${v < 0 ? '-' : ''}₹${inr.format(Math.abs(Math.round(v)))}`)
export const money2 = (v) => (v == null ? '–' : `${v < 0 ? '-' : ''}₹${inr2.format(Math.abs(v))}`)
export const num = (v) => (v == null ? '–' : inr.format(v))
export const pct = (v) => (v == null ? '–' : `${v.toFixed(1)}%`)
export const tone = (v) => (v == null || v === 0 ? '' : v < 0 ? 'neg' : 'pos')

export function previousMonth() {
  const d = new Date()
  d.setMonth(d.getMonth() - 1)
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}`
}

/** 'neg' when a formatted amount starts with a minus sign. */
export const signClass = (s) => (typeof s === 'string' && s.startsWith('-') ? 'neg' : '')

const MONTH_NAMES = ['January', 'February', 'March', 'April', 'May', 'June', 'July', 'August', 'September', 'October', 'November', 'December']
export const monthNames = MONTH_NAMES
/** '2026-10' -> 'October 2026' */
export const monthLabel = (ym) => {
  const [y, m] = String(ym).split('-')
  return MONTH_NAMES[Number(m) - 1] ? `${MONTH_NAMES[Number(m) - 1]} ${y}` : String(ym)
}

/** ₹4.6L, ₹2.3Cr, ₹12.5K: short amounts for tiles. Indian lakh and crore, not million. */
export function moneyCompact(v) {
  if (v == null) return '–'
  const a = Math.abs(v)
  const sign = v < 0 ? '-' : ''
  const trim = (x) => String(Number(x.toFixed(1)))
  if (a >= 1e7) return `${sign}₹${trim(a / 1e7)}Cr`
  if (a >= 1e5) return `${sign}₹${trim(a / 1e5)}L`
  if (a >= 1e4) return `${sign}₹${trim(a / 1e3)}K`
  return `${sign}₹${inr.format(Math.round(a))}`
}

/** '+12.5%' or '-3.0 pts' style change text. */
export function changeText(c) {
  if (!c) return '–'
  const sign = c.delta > 0 ? '+' : c.delta < 0 ? '-' : ''
  const v = Math.abs(c.delta).toFixed(1)
  return c.mode === 'pts' ? `${sign}${v} pts` : `${sign}${v}%`
}

/** '2026-11' -> 'Nov 26' */
export const monthShort = (ym) => {
  const [y, m] = String(ym).split('-')
  return MONTH_NAMES[Number(m) - 1] ? `${MONTH_NAMES[Number(m) - 1].slice(0, 3)} ${y.slice(2)}` : String(ym)
}
