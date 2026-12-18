// Loads and remembers P&L reports by month, so moving between pages does not fetch the same month again.
// refreshReports() forgets everything: call it after an upload, a mapping, a cost or an expense changes.
import { useEffect, useState, useSyncExternalStore } from 'react'
import { getMonths, getReport, getTrend } from '../api'
import { isSampleOn } from '../sample/flag'
import { sampleMonths, sampleReport, sampleTrendRows } from '../sample/sampleData'

const store = { reports: new Map(), inflight: new Map(), trends: new Map(), version: 0, subs: new Set() }
const subscribe = (fn) => {
  store.subs.add(fn)
  return () => store.subs.delete(fn)
}
const useVersion = () => useSyncExternalStore(subscribe, () => store.version)

export function loadReport(month) {
  if (isSampleOn()) return Promise.resolve(sampleReport(month))
  if (store.reports.has(month)) return Promise.resolve(store.reports.get(month))
  if (store.inflight.has(month)) return store.inflight.get(month)
  const version = store.version
  const p = getReport(month)
    .then((r) => {
      if (version === store.version) store.reports.set(month, r)
      return r
    })
    .finally(() => store.inflight.delete(month))
  store.inflight.set(month, p)
  return p
}

export function refreshReports() {
  store.reports.clear()
  store.inflight.clear()
  store.trends.clear()
  store.version += 1
  store.subs.forEach((f) => f())
}

/** Reports for several months at once: { reports: { '2026-11': report }, errors: { '2026-10': 'message' }, loading }. */
export function useReports(months) {
  const version = useVersion()
  const key = months.join(',')
  const [state, setState] = useState({ reports: {}, errors: {}, loading: true, key: '' })
  useEffect(() => {
    let live = true
    Promise.allSettled(months.map(loadReport)).then((results) => {
      if (!live) return
      const reports = {}
      const errors = {}
      results.forEach((r, i) => {
        if (r.status === 'fulfilled') reports[months[i]] = r.value
        else errors[months[i]] = r.reason?.message || 'Could not load the report'
      })
      setState({ reports, errors, loading: false, key })
    })
    return () => {
      live = false
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key, version])
  return { ...state, loading: state.loading || state.key !== key }
}

/** One month's report: { report, error, loading }. */
export function useReport(month) {
  const { reports, errors, loading } = useReports([month])
  return { report: reports[month] || null, error: errors[month] || '', loading }
}

/** Months that have uploaded reports, newest first: { months, loading, error }. */
export function useMonths() {
  const version = useVersion()
  const [state, setState] = useState({ months: [], loading: true, error: '' })
  useEffect(() => {
    let live = true
    ;(isSampleOn() ? Promise.resolve(sampleMonths()) : getMonths())
      .then((m) => live && setState({ months: m, loading: false, error: '' }))
      .catch((e) => live && setState({ months: [], loading: false, error: e.message }))
    return () => {
      live = false
    }
  }, [version])
  return state
}

/** Monthly totals for a range of months, for the trend chart and the year so far: { rows, loading, error }. Forgotten by refreshReports(). */
export function useTrend(from, to) {
  const version = useVersion()
  const key = `${from}|${to}`
  const [state, setState] = useState({ rows: [], error: '', key: '' })
  useEffect(() => {
    let live = true
    const cached = store.trends.get(key)
    const run = isSampleOn() ? Promise.resolve(sampleTrendRows(from, to)) : cached ? Promise.resolve(cached) : getTrend(from, to).then((rows) => {
      store.trends.set(key, rows)
      return rows
    })
    run.then((rows) => live && setState({ rows, error: '', key })).catch((e) => live && setState({ rows: [], error: e.message, key }))
    return () => {
      live = false
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [key, version])
  return { rows: state.rows, error: state.error, loading: state.key !== key }
}
