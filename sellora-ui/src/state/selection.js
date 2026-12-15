// The shared selection: month, compare-to-previous and channel. They live in the URL (so a page can be shared or reloaded)
// and the month is also remembered in this browser for the next visit.
import { previousMonth } from '../format'
import { prevMonthOf } from '../lib/metrics'
import { setQuery, useQueryString } from '../site/route'

const MONTH_KEY = 'pnl_month'
export const CHANNELS = ['ALL', 'FLIPKART', 'MEESHO']
const validMonth = (m) => (/^\d{4}-(0[1-9]|1[0-2])$/.test(m || '') ? m : null)

export function useSelection() {
  const p = new URLSearchParams(useQueryString())
  const month = validMonth(p.get('month')) || validMonth(localStorage.getItem(MONTH_KEY)) || previousMonth()
  const channel = CHANNELS.includes(p.get('channel')) ? p.get('channel') : 'ALL'
  const compare = p.get('compare') !== '0'
  return {
    month,
    prevMonth: prevMonthOf(month),
    channel,
    compare,
    setMonth: (m) => {
      localStorage.setItem(MONTH_KEY, m)
      setQuery({ month: m })
    },
    setChannel: (c) => setQuery({ channel: c === 'ALL' ? null : c }),
    setCompare: (on) => setQuery({ compare: on ? null : '0' }),
  }
}
