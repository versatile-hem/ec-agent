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
