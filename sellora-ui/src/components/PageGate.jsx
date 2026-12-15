import { link } from '../site/route'
import { monthLabel } from '../format'
import { Skeleton } from './ui'
import { EmptyState } from './Wedges'

/**
 * Wraps a page's content with the loading, error and "no data yet" states, so each page only draws the happy path.
 * data comes from usePageData(). Set needData={false} for pages that work without a report (they only need the gate for errors).
 */
export default function PageGate({ data, children, needData = true, skeleton }) {
  if (data.loading && !data.full) return skeleton || <Skeleton />
  if (data.error) {
    return (
      <div className="alert error" role="alert">
        Could not load the {monthLabel(data.month)} report: {data.error}
      </div>
    )
  }
  if (needData && !data.has) {
    return (
      <div className="card">
        <EmptyState title={`No reports uploaded for ${monthLabel(data.month)}`} text="Upload the Flipkart and Meesho reports for this month to see the numbers here." />
        <p style={{ textAlign: 'center', margin: 0 }}>
          <a className="btn primary" href={`#${link('/app/upload')}`}>
            Upload {monthLabel(data.month)} reports
          </a>
        </p>
      </div>
    )
  }
  return children
}
