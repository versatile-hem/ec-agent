import { useEffect, useRef, useState } from 'react'
import { SparkIcon } from '../Icons'
import { Wedges } from '../Wedges'

// UI preview only. These are fixed sample lines, not advice from the Claude API.
// When the backend exists, replace SAMPLE with the response of the call.
const SAMPLE = {
  actions: [
    { level: 'High', title: 'Cut ads on your worst listing', why: 'It spent about 20% of its sales on ads and still lost money.', impact: 'Up to ₹7,500 a month' },
    { level: 'High', title: 'Raise the price of your best-selling product', why: 'After fees, GST and cost it leaves almost nothing per unit.', impact: 'About ₹20 more per unit' },
    { level: 'Medium', title: 'Map the listings that have no product', why: 'Their profit looks higher than it is until they carry a cost.', impact: 'A truer profit figure' },
  ],
  care: [
    'Returns are above 20% on some listings. Check photos and the title.',
    'Some settlements show no marketplace fee yet, so profit may be a little high.',
    'No fixed monthly expenses are included in this report.',
  ],
}

function DubsarMark({ size = 40 }) {
  return (
    <svg width={size} height={size} viewBox="0 0 64 64" role="img" aria-label="Dubsar" className="dubsar-mark">
      <rect width="64" height="64" rx="16" fill="var(--tq-lapis-900)" />
      <polygon points="14,18 34,18 24,46" fill="var(--tq-sand-50)" opacity="0.92" />
      <polygon points="38,22 52,22 45,42" fill="var(--tq-gold-600)" />
    </svg>
  )
}

export default function Dubsar({ month }) {
  const [state, setState] = useState('idle') // idle | thinking | done
  const timer = useRef(null)
  useEffect(() => () => clearTimeout(timer.current), [])

  const ask = () => {
    setState('thinking')
    timer.current = setTimeout(() => setState('done'), 1400)
  }

  return (
    <section className="card dubsar" aria-label="Dubsar, your ledger scribe">
      <div className="dubsar-head">
        <DubsarMark />
        <div className="dubsar-title">
          <h3>
            Dubsar <span className="muted small">your ledger scribe</span>
          </h3>
          <p className="muted">Ask Dubsar what to fix first this month.</p>
        </div>
        <button className="primary dubsar-ask" onClick={ask} disabled={state === 'thinking'}>
          <SparkIcon /> {state === 'done' ? 'Ask again' : 'Get actions'}
        </button>
      </div>

      <div aria-live="polite">
        {state === 'thinking' && (
          <div className="state" role="status">
            <Wedges spin />
            <span>Dubsar is reading {month}…</span>
          </div>
        )}

        {state === 'done' && (
          <div className="dubsar-result">
            <div className="dubsar-sample">
              <span className="status">Sample</span>
              <span className="muted small">Preview only. Dubsar is not connected yet, so these lines are examples, not advice about your numbers.</span>
            </div>

            <h4>Do this</h4>
            <ol className="actions">
              {SAMPLE.actions.map((a) => (
                <li key={a.title}>
                  <span className={`level ${a.level.toLowerCase()}`}>{a.level}</span>
                  <div>
                    <b>{a.title}</b>
                    <p className="muted small">{a.why}</p>
                  </div>
                  <span className="impact">{a.impact}</span>
                </li>
              ))}
            </ol>

            <h4>Watch out for</h4>
            <ul className="care">
              {SAMPLE.care.map((c) => (
                <li key={c}>{c}</li>
              ))}
            </ul>
          </div>
        )}
      </div>
    </section>
  )
}
