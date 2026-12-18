// The parts of the Command Center's executive view: the headline, tiles with a trend line, the month-by-month table and the grouped actions.
import { moneyCompact, monthShort, num, pct } from '../../format'
import { ArrowIcon } from '../Icons'
import InfoTip from '../InfoTip'
import { link } from '../../site/route'

/** "▲ ₹81.7K" or "▲ 12.5%": a money change, in rupees when a percentage would mislead. Green when the move is good. */
export function MoneyDelta({ c, vs = 'last month', compact = false }) {
  if (!c) return null
  const cls = c.good === null ? 'flat' : c.good ? 'pos' : 'neg'
  const text = c.asAmount || c.pct == null ? moneyCompact(Math.abs(c.amount)) : `${Math.abs(c.pct).toFixed(1)}%`
  return (
    <span className={`pill change ${cls} ${compact ? 'tiny' : ''}`} title={`Compared with ${vs}`}>
      {c.direction !== 'flat' && <ArrowIcon dir={c.direction} />}
      {c.direction === 'flat' ? 'No change' : text}
    </span>
  )
}

/** A tiny line of the last few months. A month with no report leaves a gap. */
export function Spark({ values, color = 'var(--chart-1)', label = 'Last months' }) {
  const live = values.filter((v) => v != null)
  if (live.length < 2) return <span className="spark-empty" aria-hidden="true" />
  const W = 96
  const H = 28
  const lo = Math.min(...live)
  const hi = Math.max(...live)
  const span = hi - lo || 1
  const x = (i) => (values.length === 1 ? 0 : (i / (values.length - 1)) * (W - 4) + 2)
  const y = (v) => H - 3 - ((v - lo) / span) * (H - 6)
  const segs = []
  let cur = []
  values.forEach((v, i) => {
    if (v == null) {
      if (cur.length) segs.push(cur)
      cur = []
    } else cur.push(`${x(i).toFixed(1)},${y(v).toFixed(1)}`)
  })
  if (cur.length) segs.push(cur)
  const lastI = values.map((v) => v != null).lastIndexOf(true)
  return (
    <svg className="spark" width={W} height={H} viewBox={`0 0 ${W} ${H}`} role="img" aria-label={label}>
      {segs.map((s, i) => (s.length > 1 ? <polyline key={i} points={s.join(' ')} fill="none" stroke={color} strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" /> : null))}
      <circle cx={x(lastI)} cy={y(values[lastI])} r="2.6" fill={color} />
    </svg>
  )
}

/** The big number tile of the board: value, change, and the last months as a line. */
export function BoardKpi({ label, value, tone, delta, spark, color, info, to, sub }) {
  const body = (
    <>
      <div className="kpi-label">
        {label}
        <InfoTip text={info} label={label} />
      </div>
      <div className={`kpi-value ${tone || ''}`}>{value}</div>
      <div className="kpi-foot">
        {delta || (sub ? <span className="muted small">{sub}</span> : <span />)}
        {spark && <Spark values={spark} color={color} label={`${label}, last months`} />}
      </div>
    </>
  )
  return to ? (
    <a className="kpi board-kpi link-tile" href={`#${to}`}>{body}</a>
  ) : (
    <div className="kpi board-kpi">{body}</div>
  )
}

const DOT = { good: 'green', bad: 'red', warn: 'amber' }

/** Two or three plain sentences: what happened this month, what moved it, what to watch. */
export function Headline({ monthLabel, lines }) {
  if (!lines.length) return null
  return (
    <section className="card headline" aria-label={`${monthLabel} in short`}>
      <div className="headline-month">{monthLabel}<span className="muted small"> in short</span></div>
      <ul>
        {lines.map((l) => (
          <li key={l.text}>
            <span className={`dot ${DOT[l.tone] || 'na'}`} aria-hidden="true" />
            <span>{l.text}</span>
          </li>
        ))}
      </ul>
    </section>
  )
}

const Cell = ({ value, d }) => (
  <td>
    <div className="bt-val">{value}</div>
    {d && <MoneyDelta c={d} compact />}
  </td>
)

/**
 * Month by month: one row per month with each month's change on the one before. Click a row to make it the month
 * the whole app shows. The picked month is highlighted. A month with no report says so instead of showing zeros.
 */
export function MonthTable({ rows, total, picked, onPick, rangeLabel, expected }) {
  return (
    <div className="card table-card board-table">
      <table>
        <thead>
          <tr>
            <th className="left">Month</th>
            <th>Sales</th>
            <th>Net profit</th>
            <th>Margin</th>
            <th>Ad spend</th>
            <th>Units sold</th>
            <th>Return rate</th>
          </tr>
        </thead>
        <tbody>
          {rows.map((r) =>
            r.has ? (
              <tr key={r.month} className={`pick ${r.month === picked ? 'now' : ''}`} onClick={() => onPick(r.month)} tabIndex={0} aria-current={r.month === picked ? 'true' : undefined}
                onKeyDown={(e) => (e.key === 'Enter' || e.key === ' ') && (e.preventDefault(), onPick(r.month))}>
                <td className="left"><b>{monthShort(r.month)}</b></td>
                <Cell value={moneyCompact(r.sales)} d={r.d?.sales} />
                <td className={r.profit < 0 ? 'neg' : ''}><div className="bt-val">{moneyCompact(r.profit)}</div>{r.d?.profit && <MoneyDelta c={r.d.profit} compact />}</td>
                <td className={r.margin != null && r.margin < 0 ? 'neg' : ''}>{pct(r.margin)}</td>
                <td><div className="bt-val">{moneyCompact(r.ads)}</div><span className="muted small">{pct(r.adsPct)} of sales</span></td>
                <Cell value={num(r.units)} d={r.d?.units} />
                <td>{pct(r.returnRate)}</td>
              </tr>
            ) : (
              <tr key={r.month} className="gap">
                <td className="left"><b>{monthShort(r.month)}</b></td>
                <td colSpan={6} className="muted small">No report uploaded</td>
              </tr>
            ),
          )}
        </tbody>
        {total && (
          <tfoot>
            <tr>
              <td className="left"><b>Total</b><div className="muted small">{total.months} of {expected} months</div></td>
              <td><b>{moneyCompact(total.sales)}</b></td>
              <td className={total.profit < 0 ? 'neg' : ''}><b>{moneyCompact(total.profit)}</b></td>
              <td><b>{pct(total.margin)}</b></td>
              <td><b>{moneyCompact(total.ads)}</b><div className="muted small">{pct(total.adsPct)} of sales</div></td>
              <td><b>{num(total.units)}</b></td>
              <td />
            </tr>
          </tfoot>
        )}
      </table>
      <p className="muted small bt-note">{rangeLabel}. Click a month to show it across the whole app.</p>
    </div>
  )
}

/** The few real problems, each with what it costs and a button to fix it. */
export function ActionGroups({ groups }) {
  if (!groups.length) return <p className="muted">Nothing needs action this month.</p>
  return (
    <ul className="action-groups">
      {groups.map((g) => (
        <li key={g.kind} className="card">
          <div className="ag-main">
            <b>{g.count} {g.unit}{g.count === 1 ? '' : 's'}</b>
            <span>{g.title}</span>
            {g.top && <small className="muted">Biggest: {g.top.channelSku}</small>}
          </div>
          <div className="ag-side">
            <span className="ag-impact" title="Rupee impact, biggest listing first">{moneyCompact(g.impact)}</span>
            <a className="btn small" href={`#${link(g.to)}`}>Fix</a>
          </div>
        </li>
      ))}
    </ul>
  )
}
