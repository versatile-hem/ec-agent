// Small hand-drawn SVG charts. Colours come from the theme tokens (--chart-1 ... --chart-5), so they follow light and dark mode.
import { useEffect, useState } from 'react'
import { money, moneyCompact } from '../format'

/**
 * Width in pixels of the element the returned ref is put on, kept up to date. SVG text then stays its real size
 * instead of shrinking with the chart. The ref is a function, so it also works when the element only appears
 * later (a chart that first shows "loading" and then draws once the data arrives).
 */
function useWidth() {
  const [el, setEl] = useState(null)
  const [width, setWidth] = useState(0)
  useEffect(() => {
    if (!el || typeof ResizeObserver === 'undefined') return undefined
    const ro = new ResizeObserver(([entry]) => setWidth(Math.round(entry.contentRect.width)))
    ro.observe(el)
    return () => ro.disconnect()
  }, [el])
  return [setEl, width]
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

/** A round step (1, 2, 2.5 or 5 times a power of ten) near `raw`, so the grid lines land on tidy amounts. */
function niceStep(raw) {
  if (!(raw > 0)) return 1
  const pow = 10 ** Math.floor(Math.log10(raw))
  const f = raw / pow
  return (f <= 1 ? 1 : f <= 2 ? 2 : f <= 2.5 ? 2.5 : f <= 5 ? 5 : 10) * pow
}

/**
 * Several lines over the same months. points: [{ label, values: { [seriesKey]: number | null } }],
 * series: [{ key, label, color, dashed }]. A null value is a gap: the line breaks there and no dot is drawn.
 * The legend switches lines on and off (one stays on), and hovering, touching or arrow keys show every
 * value for one month. Money in the tooltip is written in full.
 */
export function LineChart({ points, series, format = moneyCompact, formatFull = money, height = 280, name = 'Trend' }) {
  const [ref, W] = useWidth()
  const [off, setOff] = useState(() => new Set())
  const [hover, setHover] = useState(null)
  const has = (p) => Object.values(p.values).some((v) => v != null)
  if (points.filter(has).length < 2) return <p className="muted small">A trend needs at least two months of uploaded reports.</p>

  const live = series.filter((x) => !off.has(x.key))
  const toggle = (key) => {
    const next = new Set(off)
    if (next.has(key)) next.delete(key)
    else if (live.length > 1) next.add(key)
    setOff(next)
  }

  const H = height
  const pad = { l: 56, r: 20, t: 14, b: 30 }
  const crowded = (W - pad.l - pad.r) / points.length < 58 // twelve months in a narrow chart: show 'Apr', not 'Apr 26'
  const all = live.flatMap((x) => points.map((p) => p.values[x.key])).filter((v) => v != null)
  const rawLo = Math.min(0, ...all)
  const rawHi = Math.max(0, ...all)
  const step = niceStep((rawHi - rawLo || 1) / 4)
  const lo = Math.floor(rawLo / step) * step
  const hi = Math.ceil(rawHi / step) * step || step
  const ticks = []
  for (let t = lo; t <= hi + step / 2; t += step) ticks.push(Math.round(t * 100) / 100)
  const plotW = Math.max(W - pad.l - pad.r, 1)
  const x = (i) => pad.l + (i * plotW) / (points.length - 1)
  const y = (v) => pad.t + ((hi - v) * (H - pad.t - pad.b)) / (hi - lo || 1)
  const at = (clientX, el) => {
    const box = el.getBoundingClientRect()
    const i = Math.round(((clientX - box.left - pad.l) / plotW) * (points.length - 1))
    setHover(Math.max(0, Math.min(points.length - 1, i)))
  }
  const onKey = (e) => {
    if (e.key !== 'ArrowLeft' && e.key !== 'ArrowRight') return
    e.preventDefault()
    const dir = e.key === 'ArrowRight' ? 1 : -1
    setHover((h) => Math.max(0, Math.min(points.length - 1, (h == null ? (dir > 0 ? -1 : points.length) : h) + dir)))
  }
  const tipLeft = hover == null ? 0 : Math.min(Math.max(x(hover), 90), Math.max(W - 90, 90))

  return (
    <div className="line-chart">
      <div className="chart-legend" role="group" aria-label="Lines shown">
        {series.map((x2) => (
          <button key={x2.key} type="button" className="legend-chip" aria-pressed={!off.has(x2.key)} onClick={() => toggle(x2.key)}>
            <svg width="22" height="10" aria-hidden="true"><line x1="1" x2="21" y1="5" y2="5" stroke={x2.color} strokeWidth="3" strokeDasharray={x2.dashed ? '5 3' : undefined} strokeLinecap="round" /></svg>
            {x2.label}
          </button>
        ))}
      </div>
      <div ref={ref} className="chart-box chart-wrap">
        {W > 0 && (
          <>
            <svg
              className="chart" width={W} height={H} viewBox={`0 0 ${W} ${H}`} tabIndex={0} role="img"
              aria-label={`${name}: ${points.map((p) => `${p.label} ${has(p) ? live.map((x2) => `${x2.label} ${p.values[x2.key] == null ? 'none' : format(p.values[x2.key])}`).join(', ') : 'no report'}`).join('; ')}`}
              onPointerMove={(e) => at(e.clientX, e.currentTarget)} onPointerDown={(e) => at(e.clientX, e.currentTarget)}
              onPointerLeave={(e) => e.pointerType === 'mouse' && setHover(null)} onKeyDown={onKey} onBlur={() => setHover(null)}
            >
              {ticks.map((t) => (
                <g key={t}>
                  <line x1={pad.l} x2={W - pad.r} y1={y(t)} y2={y(t)} stroke="var(--chart-grid)" strokeWidth={t === 0 ? 1.5 : 1} />
                  <text x={pad.l - 8} y={y(t) + 4} textAnchor="end" className="chart-axis">{format(t)}</text>
                </g>
              ))}
              {points.map((p, i) => (
                <text key={p.label} x={x(i)} y={H - 8} textAnchor="middle" className="chart-axis">{crowded ? p.label.split(' ')[0] : p.label}</text>
              ))}
              {hover != null && <line x1={x(hover)} x2={x(hover)} y1={pad.t} y2={H - pad.b} stroke="var(--text-muted)" strokeWidth="1" strokeDasharray="3 3" />}
              {live.map((x2) => (
                <g key={x2.key}>
                  <path
                    d={points.map((p, i) => {
                      const v = p.values[x2.key]
                      if (v == null) return ''
                      return `${points[i - 1]?.values[x2.key] == null ? 'M' : 'L'}${x(i).toFixed(1)},${y(v).toFixed(1)}`
                    }).join(' ')}
                    fill="none" stroke={x2.color} strokeWidth="2.5" strokeLinejoin="round" strokeLinecap="round" strokeDasharray={x2.dashed ? '6 4' : undefined}
                  />
                  {points.map((p, i) => (p.values[x2.key] == null ? null : (
                    <circle key={p.label} cx={x(i)} cy={y(p.values[x2.key])} r={hover === i ? 6 : 4} fill="var(--surface)" stroke={x2.color} strokeWidth="2.5" />
                  )))}
                </g>
              ))}
            </svg>
            {hover != null && (
              <div className="chart-tip" style={{ left: tipLeft }} role="status">
                <b>{points[hover].label}</b>
                {has(points[hover])
                  ? live.map((x2) => (
                    <div key={x2.key}><i style={{ background: x2.color }} />{x2.label}<span>{points[hover].values[x2.key] == null ? '–' : formatFull(points[hover].values[x2.key])}</span></div>
                  ))
                  : <div className="muted">No report uploaded for this month</div>}
              </div>
            )}
          </>
        )}
      </div>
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
