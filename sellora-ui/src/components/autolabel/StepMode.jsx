import { useState } from 'react'
import { checkLabelsNow, saveLabelSettings } from '../../api'
import { canTurnOn, MODES } from '../../autolabel/labelStatus'
import { go } from '../../site/route'
import { useToast } from '../toastContext'

const EVERY = [5, 10, 15, 30, 60]

/** Step 4: how much Tamqor does by itself, and the rules it keeps to. */
export default function StepMode({ settings, agents, reload, onBack }) {
  const toast = useToast()
  const [mode, setMode] = useState(settings.mode || 'TEST')
  const [r, setR] = useState({
    allDay: settings.allDay, windowStart: settings.windowStart || '09:00', windowEnd: settings.windowEnd || '19:00', intervalMinutes: settings.intervalMinutes || 5,
    batchSize: settings.batchSize || 10, gapSeconds: settings.gapSeconds || 0, stopAfterOrders: settings.stopAfterOrders ?? '', dispatchWhen: settings.dispatchWhen || 'PRINT',
    alertEmail: settings.alertEmail || '', dailySummary: !!settings.dailySummary,
  })
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const check = canTurnOn(settings, agents, mode)
  const set = (k) => (e) => setR({ ...r, [k]: e.target.type === 'checkbox' ? e.target.checked : e.target.value })

  async function turnOn() {
    setBusy(true)
    setError('')
    try {
      await saveLabelSettings({
        ...r, stopAfterOrders: r.stopAfterOrders === '' ? null : Number(r.stopAfterOrders), intervalMinutes: Number(r.intervalMinutes), batchSize: Number(r.batchSize),
        gapSeconds: Number(r.gapSeconds), alertEmail: r.alertEmail.trim() || null, mode, enabled: true, paused: false,
      })
      await reload()
      await checkLabelsNow().catch(() => {}) // so the next screen is not out of date
      toast.ok(mode === 'TEST' ? 'Test run started. Nothing will change on Flipkart.' : 'Auto-labels are on')
      go('/app/operations/orders')
    } catch (e) {
      setError(e.message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="al-step-body">
      <h2>How much should Tamqor do?</h2>
      {error && <div className="alert error" role="alert">{error}</div>}
      <div className="al-modes" role="radiogroup" aria-label="Mode">
        {Object.entries(MODES).map(([id, m]) => (
          <label key={id} className={`al-mode ${mode === id ? 'selected' : ''}`}>
            <input type="radio" name="mode" checked={mode === id} onChange={() => setMode(id)} />
            <b>{m.label}</b>{id === 'TEST' && <span className="al-pill ok">Start here</span>}
            <span className="muted small">{m.blurb}</span>
          </label>
        ))}
      </div>

      <div className="card">
        <h3>Rules</h3>
        <div className="form-grid">
          <label className="check"><input type="checkbox" checked={r.allDay} onChange={set('allDay')} /> Run all day</label>
          {!r.allDay && (
            <>
              <label>From<input type="time" value={r.windowStart} onChange={set('windowStart')} /></label>
              <label>To<input type="time" value={r.windowEnd} onChange={set('windowEnd')} /></label>
            </>
          )}
          <label>Check for new orders every
            <select value={r.intervalMinutes} onChange={set('intervalMinutes')}>{EVERY.map((m) => <option key={m} value={m}>{m} minutes</option>)}</select>
          </label>
          <label>Orders at a time<input type="number" min="1" max="20" value={r.batchSize} onChange={set('batchSize')} /></label>
          <label>Gap between orders (seconds)<input type="number" min="0" max="10" value={r.gapSeconds} onChange={set('gapSeconds')} /></label>
          <label>Stop after this many orders a day (optional)<input type="number" min="1" value={r.stopAfterOrders} onChange={set('stopAfterOrders')} placeholder="No limit" /></label>
          <label>Mark ready to dispatch
            <select value={r.dispatchWhen} onChange={set('dispatchWhen')}>
              <option value="PRINT">Right after printing</option>
              <option value="MANUAL">When I press the button</option>
            </select>
          </label>
          <label>Send alerts to<input type="email" value={r.alertEmail} onChange={set('alertEmail')} placeholder="you@example.com" /></label>
          <label className="check"><input type="checkbox" checked={r.dailySummary} onChange={set('dailySummary')} /> Email me a summary at 8 PM</label>
        </div>
      </div>

      {!check.ok && <div className="alert warn" role="status">{check.why}</div>}
      <div className="al-nav">
        <button type="button" onClick={onBack}>Back</button>
        <button type="button" className="primary" disabled={busy || !check.ok} onClick={turnOn}>
          {busy ? 'Saving…' : settings.enabled ? 'Save changes' : mode === 'TEST' ? 'Start test run' : 'Turn on auto-labels'}
        </button>
      </div>
    </div>
  )
}
