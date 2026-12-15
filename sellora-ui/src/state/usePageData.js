import { useMemo } from 'react'
import { hasData, needsActionItems, adsAboveContribution, scopeReport } from '../lib/metrics'
import { useReports } from './reports'
import { useSelection } from './selection'

/**
 * What most pages need: the shared selection, this month's report narrowed to the channel,
 * and last month's (only when "compare" is on and last month has data).
 */
export function usePageData() {
  const sel = useSelection()
  const months = sel.compare ? [sel.month, sel.prevMonth] : [sel.month]
  const { reports, errors, loading } = useReports(months)
  const full = reports[sel.month] || null
  const prevFull = sel.compare ? reports[sel.prevMonth] || null : null
  const error = errors[sel.month] || ''
  return useMemo(
    () => ({
      ...sel,
      full,
      report: scopeReport(full, sel.channel),
      prev: hasData(prevFull) ? scopeReport(prevFull, sel.channel) : null,
      loading,
      error,
      has: hasData(full),
    }),
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [sel.month, sel.channel, sel.compare, full, prevFull, loading, error],
  )
}

/** Counts shown on the sidebar badges and the alerts bell. */
export function useBadges() {
  const { report } = usePageData()
  return useMemo(() => {
    if (!report) return { unmapped: 0, ads: 0, alerts: 0, items: [] }
    const items = needsActionItems(report)
    return {
      unmapped: report.summary?.listingsUnmapped || 0,
      ads: (report.listings || []).filter(adsAboveContribution).length,
      alerts: items.length,
      items,
    }
  }, [report])
}
