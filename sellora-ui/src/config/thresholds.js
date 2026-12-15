// Status-dot rules for the Command Center. Defaults come from the brief; Settings can change them (saved in this browser).
// higherIsWorse true: a value at or above `red` is red, at or above `amber` is amber. false: below `red` is red, below `amber` is amber.

export const DEFAULT_THRESHOLDS = {
  returnRate: { label: 'Return rate (%)', amber: 10, red: 15, higherIsWorse: true },
  adsPct: { label: 'Ads as % of sales', amber: 8, red: 12, higherIsWorse: true },
  margin: { label: 'Net margin (%)', amber: 12, red: 5, higherIsWorse: false },
  topSku: { label: 'Share of revenue from the top product (%)', amber: 50, red: 70, higherIsWorse: true },
  // any unmapped listing turns Catalogue amber
  unmapped: { label: 'Unmapped listings', amber: 1, red: Infinity, higherIsWorse: true },
}

const KEY = 'tamqor_thresholds'

export function loadThresholds() {
  try {
    const saved = JSON.parse(localStorage.getItem(KEY) || '{}')
    const out = {}
    for (const k of Object.keys(DEFAULT_THRESHOLDS)) {
      const d = DEFAULT_THRESHOLDS[k]
      const s = saved[k] || {}
      out[k] = { ...d, amber: Number.isFinite(s.amber) ? s.amber : d.amber, red: s.red === null || Number.isFinite(s.red) ? (s.red ?? d.red) : d.red }
    }
    return out
  } catch {
    return DEFAULT_THRESHOLDS
  }
}

export function saveThresholds(values) {
  const slim = {}
  for (const k of Object.keys(values)) slim[k] = { amber: values[k].amber, red: Number.isFinite(values[k].red) ? values[k].red : null }
  localStorage.setItem(KEY, JSON.stringify(slim))
}

export function resetThresholds() {
  localStorage.removeItem(KEY)
}
