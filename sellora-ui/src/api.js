const KEY = 'pnl_token'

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
  const res = await fetch(path, { ...opts, headers })
  if (res.ok) return res
  let message = `Request failed (${res.status})`
  try {
    const body = await res.json()
    message = body.error || body.message || message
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
  const res = await fetch('/api/auth/login', {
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

/** Adds a product or changes its cost. effectiveFrom ('2026-11-01') is optional; empty means every month. */
export async function setCost({ itemSku, itemName, costPrice, saleGstRate, effectiveFrom }) {
  return (
    await call('/api/pnl/costs', {
      method: 'PUT',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ itemSku, itemName, costPrice, saleGstRate, effectiveFrom: effectiveFrom || null }),
    })
  ).json()
}

// ---------------------------------------------------------------- accounts and Google sign-in

/** Public: tells the page whether to show the Google button, and which client id to use. */
export async function getGoogleConfig() {
  const res = await fetch('/api/auth/google/config')
  if (!res.ok) return { enabled: false, clientId: '', inviteOnly: false }
  return res.json()
}

/** Sends Google's ID token to the server, which checks it and returns Tamqor's own session token. */
export async function googleLogin(credential) {
  const res = await fetch('/api/auth/google', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ credential }),
  })
  if (!res.ok) {
    let message = `Google sign-in failed (${res.status})`
    try {
      const b = await res.json()
      message = b.error || b.message || message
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
