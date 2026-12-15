// The signed-in seller's plan, loaded once and shared by every component that asks. refreshSubscription() reloads it
// (after a plan change, or when a change was refused with 402 because the plan ended). The old value stays on screen
// until the new one arrives, so the banner does not flicker.
import { useEffect, useSyncExternalStore } from 'react'
import { getSubscription } from '../api'

const store = { sub: null, error: '', inflight: false, subs: new Set() }
const subscribe = (fn) => {
  store.subs.add(fn)
  return () => store.subs.delete(fn)
}
const emit = () => store.subs.forEach((f) => f())

function load(force) {
  if (store.inflight || (store.sub && !force)) return
  store.inflight = true
  getSubscription()
    .then((s) => {
      store.sub = s
      store.error = ''
    })
    .catch((e) => {
      store.error = e.message
    })
    .finally(() => {
      store.inflight = false
      emit()
    })
}

export const refreshSubscription = () => load(true)

if (typeof window !== 'undefined') window.addEventListener('tamqor:plan-changed', refreshSubscription)

/** { sub, error, loading }. sub is null until it has loaded. */
export function useSubscription() {
  const sub = useSyncExternalStore(subscribe, () => store.sub)
  const error = useSyncExternalStore(subscribe, () => store.error)
  useEffect(() => {
    load(false)
  }, [sub])
  return { sub, error, loading: !sub && !error }
}
