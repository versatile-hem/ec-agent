import { useState } from 'react'
import { connectFlipkart, disconnectFlipkart, saveLabelSettings } from '../../api'

/** Step 1: the seller's own Flipkart API app (Application ID + secret), then the pickup location to ship from. */
export default function StepConnect({ settings, reload, onNext }) {
  const [editing, setEditing] = useState(!settings.connected)
  const [appId, setAppId] = useState(settings.appId || '')
  const [secret, setSecret] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')
  const [found, setFound] = useState(null) // what the connection test saw: { newOrders, locations }
  const [loc, setLoc] = useState(settings.locationId || '')

  async function test() {
    setBusy(true)
    setError('')
    try {
      const r = await connectFlipkart(appId.trim(), secret.trim())
      setFound(r)
      setSecret('')
      if (r.locationId) setLoc(r.locationId)
      setEditing(false)
      await reload()
    } catch (e) {
      setError(e.message)
    } finally {
      setBusy(false)
    }
  }

  async function disconnect() {
    if (!window.confirm('Disconnect Flipkart? Auto-labels will stop until you connect again.')) return
    try {
      await disconnectFlipkart()
      setFound(null)
      setEditing(true)
      setLoc('')
      await reload()
    } catch (e) {
      setError(e.message)
    }
  }

  async function saveAndNext() {
    setBusy(true)
    setError('')
    try {
      await saveLabelSettings({ locationId: loc.trim() })
      await reload()
      onNext()
    } catch (e) {
      setError(e.message)
    } finally {
      setBusy(false)
    }
  }

  const locations = found?.locations || []
  return (
    <div className="al-step-body">
      <h2>Connect your Flipkart seller account</h2>
      <p className="muted">Tamqor uses your own Flipkart API app, so you stay in control and can switch it off in Flipkart at any time.</p>

      <div className="al-choice">
        <label className="al-radio selected">
          <input type="radio" checked readOnly /> <b>Use my Flipkart API app</b>
          <span className="muted small">Find the Application ID and secret in Flipkart Seller Hub › Manage Profile › Developer Access.</span>
        </label>
        <label className="al-radio disabled">
          <input type="radio" disabled /> <b>Sign in with Flipkart</b> <span className="al-pill soft">Coming soon</span>
          <span className="muted small">Needs Flipkart to approve Tamqor as a partner.</span>
        </label>
      </div>

      {error && <div className="alert error" role="alert">{error}</div>}

      {editing ? (
        <form className="form-grid" method="post" action="#/app/operations/labels-setup" onSubmit={(e) => { e.preventDefault(); test() }} autoComplete="off">
          <label>Application ID<input value={appId} onChange={(e) => setAppId(e.target.value)} autoComplete="off" spellCheck="false" /></label>
          <label>Application secret<input type="password" value={secret} onChange={(e) => setSecret(e.target.value)} autoComplete="new-password" spellCheck="false" /></label>
          <div className="al-actions">
            <button type="submit" className="primary" disabled={busy || !appId.trim() || !secret.trim()}>{busy ? 'Checking with Flipkart…' : 'Test connection'}</button>
            {settings.connected && <button type="button" onClick={() => setEditing(false)}>Cancel</button>}
          </div>
          <p className="muted small">Your secret is stored encrypted on our server and is never shown again, here or to anyone at Tamqor.</p>
        </form>
      ) : (
        <div className="card al-ok">
          <b>✓ Connected</b>
          <span className="muted small">Application ID {settings.appId}</span>
          {found && <span>{found.newOrders} new order{found.newOrders === 1 ? '' : 's'} waiting at Flipkart right now.</span>}
          <div className="al-actions">
            <button type="button" onClick={() => setEditing(true)}>Change keys</button>
            <button type="button" className="ghost" onClick={disconnect}>Disconnect</button>
          </div>
        </div>
      )}

      {settings.connected && !editing && (
        <div className="form-grid">
          <label>
            Ship labels from (pickup location)
            {locations.length > 1 ? (
              <select value={loc} onChange={(e) => setLoc(e.target.value)}>
                <option value="">Choose…</option>
                {locations.map((l) => <option key={l} value={l}>{l}</option>)}
              </select>
            ) : (
              <input value={loc} onChange={(e) => setLoc(e.target.value)} placeholder="LOC…" spellCheck="false" />
            )}
            <span className="muted small">{locations.length ? 'Found in your waiting orders.' : 'Your location ID is in Seller Hub › Manage Locations. It starts with LOC.'}</span>
          </label>
        </div>
      )}

      <div className="al-nav">
        <span />
        <button type="button" className="primary" disabled={busy || !settings.connected || editing || !loc.trim()} onClick={saveAndNext}>Save and continue</button>
      </div>
      {!settings.connected && <p className="muted small">Test the connection to continue.</p>}
    </div>
  )
}
