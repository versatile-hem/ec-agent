// The sample-mode switch itself, kept apart so the report store can read it without importing the store back.
export const KEY = 'tamqor_sample'
const subs = new Set()
let on = typeof localStorage !== 'undefined' && localStorage.getItem(KEY) === '1'

export const isSampleOn = () => on
export const subscribeSample = (fn) => {
  subs.add(fn)
  return () => subs.delete(fn)
}
export function writeSample(v) {
  on = !!v
  if (on) localStorage.setItem(KEY, '1')
  else localStorage.removeItem(KEY)
  subs.forEach((f) => f())
}
