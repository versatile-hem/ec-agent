// The rules of the public "Try it" flow, kept apart from the page so they can be tested.
// Nothing here touches the server: the visitor's SKUs and file names stay in this browser tab until they sign in.

const num = (v) => {
  const n = parseFloat(String(v).replace(/,/g, ''))
  return Number.isFinite(n) && n >= 0 ? n : 0
}

/** What one unit really costs you. If you can claim the purchase GST back, it is not a cost. */
export function unitCost({ price, packing, gstRate, claimGst }) {
  const p = num(price)
  const gst = claimGst ? 0 : (p * num(gstRate)) / 100
  return Math.round((p + gst + num(packing)) * 100) / 100
}

export const skuValid = (s) => s.name.trim().length > 0 && num(s.price) > 0

export const FILE_SLOTS = [
  { id: 'flipkart-pnl', channel: 'Flipkart', label: 'Flipkart P&L report', hint: 'The seller P&L (.xlsx) with the “SKU-level P&L” sheet', accept: ['xlsx'] },
  { id: 'flipkart-ads', channel: 'Flipkart', label: 'Flipkart ads report', hint: 'The PLA campaign report (.csv)', accept: ['csv'] },
  { id: 'meesho', channel: 'Meesho', label: 'Meesho catalog report', hint: 'The catalog-level summary (.csv)', accept: ['csv'] },
]

export const extOf = (name) => (name.includes('.') ? name.split('.').pop().toLowerCase() : '')
export const fileOk = (slot, name) => slot.accept.includes(extOf(name))

/** The step a visitor may be on: step 2 needs a valid SKU, step 3 needs at least one report. */
export function furthestStep(skus, files) {
  if (!skus.some(skuValid)) return 1
  if (Object.keys(files).length === 0) return 2
  return 3
}
