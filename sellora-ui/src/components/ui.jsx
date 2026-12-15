// Small shared pieces: status dot, change pill, KPI tile, department card, banner, section header, loading skeleton.
import { changeText } from '../format'
import { ArrowIcon } from './Icons'
import InfoTip from './InfoTip'

const STATUS_TEXT = { green: 'Healthy', amber: 'Needs a look', red: 'Needs action', na: 'No data' }

/** A coloured dot with a text label for screen readers. */
export function StatusDot({ status = 'na', label }) {
  return <span className={`dot ${status}`} role="img" aria-label={label || STATUS_TEXT[status]} title={label || STATUS_TEXT[status]} />
}

/** "▲ 12.5%" pill. change comes from metrics.change(); green or red depending on whether the move is good. */
export function ChangePill({ change, vs = 'last month' }) {
  if (!change) return null
  const cls = change.good === null ? 'flat' : change.good ? 'pos' : 'neg'
  return (
    <span className={`pill change ${cls}`} title={`Compared with ${vs}`}>
      {change.direction !== 'flat' && <ArrowIcon dir={change.direction} />}
      {changeText(change)}
    </span>
  )
}

/** A number tile. `value` is already formatted. `tone` colours the number: 'pos' | 'neg'. */
export function Kpi({ label, value, info, change, tone, sub, to }) {
  const body = (
    <>
      <div className="kpi-label">
        {label}
        <InfoTip text={info} label={label} />
      </div>
      <div className={`kpi-value ${tone || ''}`}>{value}</div>
      {change ? <ChangePill change={change} /> : sub ? <div className="kpi-sub muted small">{sub}</div> : null}
    </>
  )
  return to ? (
    <a className="kpi link-tile" href={`#${to}`}>
      {body}
    </a>
  ) : (
    <div className="kpi">{body}</div>
  )
}

/** A coloured notice. kind: 'warn' | 'error' | 'info' | 'ok'. */
export function Banner({ kind = 'warn', children, action }) {
  return (
    <div className={`alert ${kind === 'info' ? '' : kind} banner`} role={kind === 'error' ? 'alert' : undefined}>
      <div>{children}</div>
      {action}
    </div>
  )
}

/** Heading for a block inside a page. */
export function Section({ title, info, actions, children }) {
  return (
    <section className="pg-section">
      <div className="pg-head">
        <h2>
          {title}
          <InfoTip text={info} label={typeof title === 'string' ? title : 'this section'} />
        </h2>
        {actions && <div className="head-actions">{actions}</div>}
      </div>
      {children}
    </section>
  )
}

/** Grey shimmering blocks while a page loads. */
export function Skeleton({ cards = 4, rows = 5 }) {
  return (
    <div className="skeleton-page" role="status" aria-label="Loading">
      <div className="kpis">
        {Array.from({ length: cards }, (_, i) => (
          <div key={i} className="kpi skeleton-block" style={{ height: 96 }} />
        ))}
      </div>
      {Array.from({ length: rows }, (_, i) => (
        <div key={i} className="skeleton-block" style={{ height: 18, width: `${95 - i * 9}%`, marginBottom: 12 }} />
      ))}
    </div>
  )
}

