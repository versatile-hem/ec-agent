// Tiny hash router: #/ (landing), #/login, #/register, #/app/... (the signed-in app).
// The part after "?" is the query: month, compare and channel are shared by every app page.
import { useSyncExternalStore } from 'react'

const raw = () => window.location.hash.replace(/^#/, '') || '/'
const splitHash = (h) => {
  const i = h.indexOf('?')
  return i < 0 ? [h || '/', ''] : [h.slice(0, i) || '/', h.slice(i + 1)]
}
const subscribe = (fn) => {
  window.addEventListener('hashchange', fn)
  return () => window.removeEventListener('hashchange', fn)
}

export const readPath = () => splitHash(raw())[0]
export const readQueryString = () => splitHash(raw())[1]

/** The query parameters every app page keeps when you move between pages. */
export const KEEP = ['month', 'compare', 'channel']

/** Goes to a path. Pass extra query values to add to or change the kept ones; null removes a value. */
export const go = (target, patch) => {
  window.location.hash = patch ? link(target, patch) : target
  window.scrollTo(0, 0)
}

/** Builds '/path?month=...&channel=...' from a path, keeping the shared selection and applying a patch. */
export function link(path, patch = {}) {
  const now = new URLSearchParams(readQueryString())
  const next = new URLSearchParams()
  for (const k of KEEP) if (now.get(k)) next.set(k, now.get(k))
  for (const [k, v] of Object.entries(patch)) {
    if (v == null || v === '') next.delete(k)
    else next.set(k, String(v))
  }
  const q = next.toString()
  return q ? `${path}?${q}` : path
}

/** Changes query values on the current page without leaving it. */
export function setQuery(patch) {
  const q = new URLSearchParams(readQueryString())
  for (const [k, v] of Object.entries(patch)) {
    if (v == null || v === '') q.delete(k)
    else q.set(k, String(v))
  }
  const s = q.toString()
  window.history.replaceState(null, '', `#${readPath()}${s ? `?${s}` : ''}`)
  window.dispatchEvent(new HashChangeEvent('hashchange'))
}

export const useRoute = () => useSyncExternalStore(subscribe, readPath)
export const useQueryString = () => useSyncExternalStore(subscribe, readQueryString)

/** One query value, or '' when it is not set. */
export function useQueryParam(name) {
  return new URLSearchParams(useQueryString()).get(name) || ''
}
