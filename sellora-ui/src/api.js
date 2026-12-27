const KEY = 'pnl_token'
// Same site by default (the dev server proxies /api, Caddy proxies it live). VITE_API_BASE_URL points it elsewhere.
const BASE = (import.meta.env.VITE_API_BASE_URL || '').replace(/\/$/, '')

export const getToken = () => sessionStorage.getItem(KEY)
export const setToken = (t) => (t ? sessionStorage.setItem(KEY, t) : sessionStorage.removeItem(KEY))

export class ApiError extends Error {
  constructor(message, status) {
    super(message)
    this.status = status
  }
}

async function call(path, opts = {}) {
  const headers = { ...(opts.headers || {}) }
  const token = getToken()
  if (token) headers.Authorization = `Bearer ${token}`
  const res = await fetch(BASE + path, { ...opts, headers })
  if (res.ok) return res
  // a plan that has ended answers 402: tell the banner so it updates without a reload
  if (res.status === 402) window.dispatchEvent(new Event('tamqor:plan-changed'))
  let message = `Request failed (${res.status})`
  try {
    const body = await res.json()
    message = body.message || body.error || message
  } catch {
    /* not JSON */
  }
  if (res.status === 401 || res.status === 403) {
    setToken(null)
    window.dispatchEvent(new Event('pnl-logout'))
    message = 'Your session has expired. Please log in again.'
  }
  throw new ApiError(message, res.status)
}

export async function login(username, password) {
  const res = await fetch(`${BASE}/api/auth/login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username, password }),
  })
  if (!res.ok) throw new ApiError(res.status === 401 ? 'Wrong username or password' : `Login failed (${res.status})`, res.status)
  const body = await res.json()
  setToken(body.token)
  return body
}

export async function uploadFile({ file, channel, type, month, force }) {
  const form = new FormData()
  form.append('file', file)
  form.append('channel', channel)
  form.append('type', type)
  form.append('month', month)
  if (force) form.append('force', 'true')
  return (await call('/api/pnl/upload', { method: 'POST', body: form })).json()
}

export async function getReport(month) {
  return (await call(`/api/pnl/report?month=${encodeURIComponent(month)}`)).json()
}

export async function downloadExcel(month) {
  const blob = await (await call(`/api/pnl/report.xlsx?month=${encodeURIComponent(month)}`)).blob()
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = `pnl-${month}.xlsx`
  a.click()
  URL.revokeObjectURL(url)
}

export async function getCosts() {
  return (await call('/api/pnl/costs')).json()
}

export async function getMappings() {
  return (await call('/api/pnl/mappings')).json()
}

/** Replaces what one channel listing is mapped to. items: [{ itemSku, qty }]. An empty list removes the mapping. */
export async function setMapping({ channel, channelSku, items }) {
  return (
    await call('/api/pnl/mappings', {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ channel, channelSku, items }),
    })
  ).json()
}

/**
 * Adds a product or changes its cost. The cost per unit is worked out by the server as
 * purchasePrice + purchaseGst (the part you cannot claim back) + packingCost.
 * effectiveFrom ('2026-11-01') is optional; empty means every month.
 */
export async function setCost({ itemSku, itemName, purchasePrice, purchaseGst, packingCost, saleGstRate, effectiveFrom }) {
  return (
    await call('/api/pnl/costs', {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ itemSku, itemName, purchasePrice, purchaseGst, packingCost, saleGstRate, effectiveFrom: effectiveFrom || null }),
    })
  ).json()
}

/** Deletes a product and its cost history. Answers 409 while marketplace listings still use it, unless force is true. */
export async function deleteProduct(itemSku, force = false) {
  return (await call(`/api/pnl/costs?itemSku=${encodeURIComponent(itemSku)}&force=${force}`, { method: 'DELETE' })).json()
}

// ---------------------------------------------------------------- accounts and Google sign-in

/** Public: tells the page whether to show the Google button, and which client id to use. */
export async function getGoogleConfig() {
  const res = await fetch(`${BASE}/api/auth/google/config`)
  if (!res.ok) return { enabled: false, clientId: '', inviteOnly: false }
  return res.json()
}

/** Sends Google's ID token to the server, which checks it and returns Tamqor's own session token. */
export async function googleLogin(credential) {
  const res = await fetch(`${BASE}/api/auth/google`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ credential }),
  })
  if (!res.ok) {
    let message = `Google sign-in failed (${res.status})`
    try {
      const b = await res.json()
      message = b.message || b.error || message
    } catch {
      /* not JSON */
    }
    throw new ApiError(message, res.status)
  }
  const body = await res.json()
  setToken(body.token)
  return body
}

export async function getProfile() {
  return (await call('/api/account/me')).json()
}

export async function updateProfile({ name, businessName, gstin, phone }) {
  return (
    await call('/api/account/me', {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ name, businessName, gstin, phone }),
    })
  ).json()
}

// ---------------------------------------------------------------- months, expenses, imports, downloads

/** Months that have uploaded reports, newest first. */
export async function getMonths() {
  return (await call('/api/pnl/months')).json()
}

/** Monthly totals from 'YYYY-MM' to 'YYYY-MM' (at most 24 months): [{ month, summary, byChannel }], only months that have reports. */
export async function getTrend(from, to) {
  return (await call(`/api/pnl/trend?from=${encodeURIComponent(from)}&to=${encodeURIComponent(to)}`)).json()
}

export async function getExpenses(month) {
  return (await call(`/api/pnl/expenses?month=${encodeURIComponent(month)}`)).json()
}

/** kind is 'FIXED_MONTHLY' or 'PER_UNIT'. */
export async function addExpense({ month, kind, category, amount, note }) {
  return (
    await call('/api/pnl/expenses', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ month, kind, category, amount, note }),
    })
  ).json()
}

export async function updateExpense(id, { kind, category, amount, note }) {
  return (
    await call(`/api/pnl/expenses/${id}`, {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ kind, category, amount, note }),
    })
  ).json()
}

export async function deleteExpense(id) {
  await call(`/api/pnl/expenses/${id}`, { method: 'DELETE' })
}

/** Copies one month's expenses into a month that has none. */
export async function copyExpenses(from, to) {
  return (await call(`/api/pnl/expenses/copy?from=${encodeURIComponent(from)}&to=${encodeURIComponent(to)}`, { method: 'POST' })).json()
}

async function importCsv(path, file) {
  const form = new FormData()
  form.append('file', file)
  return (await call(path, { method: 'POST', body: form })).json()
}
export const importMappings = (file) => importCsv('/api/pnl/mappings/import', file)
export const importCosts = (file) => importCsv('/api/pnl/costs/import', file)

async function saveBlob(path, filename) {
  const blob = await (await call(path)).blob()
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = filename
  a.click()
  URL.revokeObjectURL(url)
}
export const downloadMappingTemplate = (month, onlyUnmapped) =>
  saveBlob(`/api/pnl/mappings/template?month=${encodeURIComponent(month)}&onlyUnmapped=${onlyUnmapped ? 'true' : 'false'}`, `sku-mapping-${month}.csv`)

// ---------------------------------------------------------------- plan and billing

/** { plan, status, entitled, trialEndsAt, paidUntil, daysLeft, proPriceRupees, gstPercent, trialDays } */
export async function getSubscription() {
  return (await call('/api/account/subscription')).json()
}

/** kind: 'ENTERPRISE' or 'UPGRADE'. phone is required. */
export async function sendEnquiry({ kind, company, teamSize, phone, message }) {
  return (
    await call('/api/account/enquiries', {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ kind, company, teamSize, phone, message }),
    })
  ).json()
}

// staff only
export async function getAdminAccounts() {
  return (await call('/api/admin/accounts')).json()
}

/** plan: TRIAL | PRO | ENTERPRISE. paidUntil / trialEndsAt are ISO times. */
export async function setAccountPlan(id, { plan, paidUntil, trialEndsAt }) {
  return (
    await call(`/api/admin/accounts/${id}/subscription`, {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ plan, paidUntil, trialEndsAt }),
    })
  ).json()
}

export async function getAdminEnquiries() {
  return (await call('/api/admin/enquiries')).json()
}

export async function markEnquiryDone(id) {
  return (await call(`/api/admin/enquiries/${id}/done`, { method: 'PUT' })).json()
}

// ---------------------------------------------------------------- Flipkart auto-labels

/** JSON in and out; an empty answer (a delete) gives null. */
async function callJson(path, method = 'GET', body) {
  const opts = { method }
  if (body !== undefined) {
    opts.headers = { 'Content-Type': 'application/json' }
    opts.body = JSON.stringify(body)
  }
  const text = await (await call(path, opts)).text()
  return text ? JSON.parse(text) : null
}

export const getLabelSettings = () => callJson('/api/autolabel/settings')
export const saveLabelSettings = (patch) => callJson('/api/autolabel/settings', 'PUT', patch)
export const connectFlipkart = (appId, appSecret) => callJson('/api/autolabel/connect', 'POST', { appId, appSecret })
export const disconnectFlipkart = () => callJson('/api/autolabel/connect', 'DELETE')
export const getLabelProducts = () => callJson('/api/autolabel/products')
export const saveLabelProduct = (p) => callJson('/api/autolabel/products', 'PUT', p)
export const deleteLabelProduct = (sku) => callJson(`/api/autolabel/products?sku=${encodeURIComponent(sku)}`, 'DELETE')
export const getLabelAgents = () => callJson('/api/autolabel/agents')
export const createLabelAgent = (name) => callJson('/api/autolabel/agents', 'POST', { name })
export const removeLabelAgent = (id) => callJson(`/api/autolabel/agents/${id}`, 'DELETE')
export const sendTestLabel = () => callJson('/api/autolabel/test-label', 'POST', {})
export const getTestLabel = (id) => callJson(`/api/autolabel/test-label/${id}`)
export const confirmTestPrint = (ok) => callJson('/api/autolabel/test-label/confirm', 'POST', { ok })
export const getLabelDashboard = () => callJson('/api/autolabel/dashboard')
export const checkLabelsNow = () => callJson('/api/autolabel/check-now', 'POST', {})
export const printAllLabels = () => callJson('/api/autolabel/print-all', 'POST', {})
export const reprintLabel = (id) => callJson(`/api/autolabel/jobs/${id}/reprint`, 'POST', {})
export const markLabelReady = (id) => callJson(`/api/autolabel/jobs/${id}/mark-ready`, 'POST', {})

export async function importLabelProducts(file) {
  const form = new FormData()
  form.append('file', file)
  return (await call('/api/autolabel/products/import', { method: 'POST', body: form })).json()
}

export async function downloadLabelTemplate() {
  const blob = await (await call('/api/autolabel/products/template')).blob()
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = 'tamqor-box-sizes.csv'
  a.click()
  URL.revokeObjectURL(url)
}

/** Opens one shipment's label PDF in a new tab (the request carries the login, so it cannot be a plain link). */
export async function openLabelPdf(id) {
  const blob = await (await call(`/api/autolabel/jobs/${id}/label`)).blob()
  window.open(URL.createObjectURL(blob), '_blank', 'noopener')
}
