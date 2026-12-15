// Small hand-drawn SVG charts. Colours come from the theme tokens (--chart-1 ... --chart-5), so they follow light and dark mode.
import { useEffect, useRef, useState } from 'react'
import { moneyCompact } from '../format'

/** Width in pixels of the element the ref is attached to, kept up to date. SVG text then stays its real size instead of shrinking with the chart. */
function useWidth() {
  const ref = useRef(null)
  const [width, setWidth] = useState(0)
  useEffect(() => {
    const el = ref.current
    if (!el || typeof ResizeObserver === 'undefined') return undefined
    const ro = new ResizeObserver(([entry]) => setWidth(Math.round(entry.contentRect.width)))
    ro.observe(el)
    return () => ro.disconnect()
  }, [])
  return [ref, width]
}

const SERIES = ['var(--chart-1)', 'var(--chart-2)', 'var(--chart-3)', 'var(--chart-4)', 'var(--chart-5)']
const seriesColor = (i) => SERIES[i % SERIES.length]

/** One bar split into parts, with a legend. parts: [{ label, value }]. Parts that are zero or less are left out. */
export function SplitBar({ parts, format = moneyCompact }) {
  const live = parts.filter((p) => p.value > 0)
  const total = live.reduce((t, p) => t + p.value, 0)
  if (!total) return <p className="muted small">Nothing to split yet.</p>
  return (
    <div className="splitbar">
      <div className="split-track" role="img" aria-label={live.map((p) => `${p.label} ${((p.value / total) * 100).toFixed(0)}%`).join(', ')}>
        {live.map((p, i) => (
          <span key={p.label} style={{ width: `${(p.value / total) * 100}%`, background: seriesColor(i) }} />
        ))}
      </div>
      <ul className="split-legend">
        {live.map((p, i) => (
          <li key={p.label}>
            <i style={{ background: seriesColor(i) }} />
            <span>{p.label}</span>
            <b>{format(p.value)}</b>
            <span className="muted">{((p.value / total) * 100).toFixed(0)}%</span>
          </li>
        ))}
      </ul>
    </div>
  )
}

/** Horizontal bars for a short ranked list. rows: [{ label, sub, value, href }]. Bars grow from a zero line; losses go left in red. */
export function HBars({ rows, format = moneyCompact, empty = 'Nothing to show yet.' }) {
  if (!rows.length) return <p className="muted small">{empty}</p>
  const max = Math.max(...rows.map((r) => Math.abs(r.value)), 1)
  return (
    <ul className="hbars">
      {rows.map((r) => {
        const neg = r.value < 0
        const label = (
          <span className="hb-label">
            <span className="hb-name">{r.label}</span>
            {r.sub && <small className="muted">{r.sub}</small>}
          </span>
        )
        return (
          <li key={r.key || r.label}>
            {r.href ? <a href={`#${r.href}`}>{label}</a> : label}
            <span className="hb-track">
              <span className={`hb-bar ${neg ? 'neg' : 'pos'}`} style={{ width: `${(Math.abs(r.value) / max) * 100}%` }} />
            </span>
            <b className={neg ? 'neg' : ''}>{format(r.value)}</b>
          </li>
        )
      })}
    </ul>
  )
}

/** A line with a dot and a label per point, with a zero line when the values go below zero. points: [{ label, value }]. */
export function TrendChart({ points, format = moneyCompact, height = 190, name = 'Trend' }) {
  const [ref, W] = useWidth()
  if (points.length < 2) return <p className="muted small">A trend needs at least two months of uploaded reports.</p>
  const H = height
  const pad = { l: 28, r: 28, t: 26, b: 28 }
  const vals = points.map((p) => p.value)
  const lo = Math.min(0, ...vals)
  const hi = Math.max(0, ...vals)
  const span = hi - lo || 1
  const x = (i) => pad.l + (i * (W - pad.l - pad.r)) / (points.length - 1)
  const y = (v) => pad.t + ((hi - v) * (H - pad.t - pad.b)) / span
  const d = points.map((p, i) => `${i ? 'L' : 'M'}${x(i).toFixed(1)},${y(p.value).toFixed(1)}`).join(' ')
  return (
    <div ref={ref} className="chart-box">
      {W > 0 && (
        <svg className="chart" width={W} height={H} viewBox={`0 0 ${W} ${H}`} role="img" aria-label={`${name}: ${points.map((p) => `${p.label} ${format(p.value)}`).join(', ')}`}>
          <line x1={pad.l / 2} x2={W - pad.r / 2} y1={y(0)} y2={y(0)} stroke="var(--chart-grid)" strokeWidth="1" />
          <path d={d} fill="none" stroke="var(--chart-1)" strokeWidth="2.5" strokeLinejoin="round" strokeLinecap="round" />
          {points.map((p, i) => (
            <g key={p.label}>
              <circle cx={x(i)} cy={y(p.value)} r="4.5" fill="var(--surface)" stroke="var(--chart-1)" strokeWidth="2.5" />
              <text x={x(i)} y={y(p.value) - 10} textAnchor="middle" className="chart-val">{format(p.value)}</text>
              <text x={x(i)} y={H - 8} textAnchor="middle" className="chart-axis">{p.label}</text>
            </g>
          ))}
        </svg>
      )}
    </div>
  )
}

/**
 * Waterfall: each line moves the running total. lines: [{ key, label, value, kind: 'total' | 'cost' | 'gain' }].
 * 'total' bars stand on the zero line, the others float from where the previous bar ended. Lines that are zero are skipped.
 */
export function Waterfall({ lines, format = moneyCompact, height = 280 }) {
  const [ref, W] = useWidth()
  const bars = lines
    .filter((l) => l.kind === 'total' || l.value !== 0)
    .reduce((acc, l) => {
      const run = acc.length ? acc[acc.length - 1].to : 0
      acc.push(l.kind === 'total' ? { ...l, from: 0, to: l.value } : { ...l, from: run, to: run + l.value })
      return acc
    }, [])
  if (bars.length < 2) return null
  const H = height
  const pad = { l: 8, r: 8, t: 28, b: 34 }
  const all = bars.flatMap((b) => [b.from, b.to])
  const lo = Math.min(0, ...all)
  const hi = Math.max(0, ...all)
  const span = hi - lo || 1
  const y = (v) => pad.t + ((hi - v) * (H - pad.t - pad.b)) / span
  const slot = (W - pad.l - pad.r) / bars.length
  const bw = Math.max(10, Math.min(64, slot * 0.64))
  const small = slot < 58
  const colour = (b) => (b.kind === 'total' ? (b.value < 0 ? 'var(--neg)' : 'var(--chart-1)') : b.kind === 'gain' ? 'var(--pos)' : 'var(--chart-3)')
  return (
    <div ref={ref} className="chart-box">
      {W > 0 && (
        <svg className="chart" width={W} height={H} viewBox={`0 0 ${W} ${H}`} role="img" aria-label={`Waterfall from sales to profit: ${bars.map((b) => `${b.label} ${format(b.value)}`).join(', ')}`}>
          <line x1={pad.l} x2={W - pad.r} y1={y(0)} y2={y(0)} stroke="var(--chart-grid)" strokeWidth="1" />
          {bars.map((b, i) => {
            const cx = pad.l + slot * i + slot / 2
            const top = y(Math.max(b.from, b.to))
            const h = Math.max(2, Math.abs(y(b.from) - y(b.to)))
            return (
              <g key={b.key}>
                <rect x={cx - bw / 2} y={top} width={bw} height={h} rx="3" fill={colour(b)} />
                {i < bars.length - 1 && b.kind !== 'total' && <line x1={cx + bw / 2} x2={cx + slot - bw / 2} y1={y(b.to)} y2={y(b.to)} stroke="var(--chart-grid)" strokeDasharray="3 3" />}
                <text x={cx} y={top - 7} textAnchor="middle" className={`chart-val ${small ? 'tiny' : ''}`}>{b.kind !== 'total' && b.value > 0 ? '+' : ''}{format(b.value)}</text>
                <text x={cx} y={H - 12} textAnchor="middle" className={`chart-axis ${small ? 'tiny' : ''}`}>{b.short || b.label}</text>
              </g>
            )
          })}
        </svg>
      )}
    </div>
  )
}
