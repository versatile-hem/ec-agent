// Sample mode: while it is on, the report screens show made-up figures instead of the seller's own. It lives in this
// browser only (localStorage) and is never sent to the server. Turning it on or off reloads every screen's data.
import { useSyncExternalStore } from 'react'
import { refreshReports } from '../state/reports'
import { isSampleOn, KEY, subscribeSample, writeSample } from './flag'

export function setSampleMode(on) {
  writeSample(on)
  refreshReports()
}

export const useSampleMode = () => useSyncExternalStore(subscribeSample, isSampleOn)
export { isSampleOn, KEY }
