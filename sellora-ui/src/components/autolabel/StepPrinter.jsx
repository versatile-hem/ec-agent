import { useEffect, useRef, useState } from 'react'
import { confirmTestPrint, createLabelAgent, getLabelAgents, getTestLabel, removeLabelAgent, saveLabelSettings, sendTestLabel } from '../../api'
import { LABEL_SIZES } from '../../autolabel/labelStatus'
import useLoad from '../../autolabel/useLoad'
import EnquiryDialog from '../billing/EnquiryDialog'
import { useToast } from '../toastContext'

/** Step 3: the print app on the computer next to the printer, which printer and label size to use, and a test label. */
export default function StepPrinter({ settings, reload, profile, onNext, onBack }) {
  const toast = useToast()
  const agents = useLoad(getLabelAgents, 5000)
  const [fresh, setFresh] = useState(null) // the secret of a just-created print app, shown once
  const [error, setError] = useState('')
  const [asking, setAsking] = useState(false)
  const [printer, setPrinter] = useState(settings.printerName || '')
  const [size, setSize] = useState(`${settings.labelWidthMm}x${settings.labelHeightMm}`)
  const [test, setTest] = useState(null) // { id, status }
  const timer = useRef(null)

  const list = agents.data || []
  const online = list.find((a) => a.online)
  const printers = [...new Set(list.flatMap((a) => a.printers || []))]

  useEffect(() => () => clearInterval(timer.current), [])

  async function create() {
    setError('')
    try {
      const a = await createLabelAgent('Print app')
      setFresh(a)
      await agents.reload()
      await reload()
    } catch (e) {
      setError(e.message)
    }
  }

  async function remove(id) {
    if (!window.confirm('Remove this print app? It stops working at once.')) return
    try {
      await removeLabelAgent(id)
      setFresh(null)
      await agents.reload()
    } catch (e) {
      setError(e.message)
    }
  }

  async function saveChoice() {
    const s = LABEL_SIZES.find((x) => x.id === size) || LABEL_SIZES[0]
    await saveLabelSettings({ printerName: printer.trim() || null, labelWidthMm: s.w, labelHeightMm: s.h })
    await reload()
  }

  async function printTest() {
    setError('')
    try {
      await saveChoice()
      const r = await sendTestLabel()
      setTest({ id: r.jobId, status: 'LABEL_READY' })
      let tries = 0
      clearInterval(timer.current)
      timer.current = setInterval(async () => {
        tries += 1
        try {
          const t = await getTestLabel(r.jobId)
          setTest({ id: r.jobId, status: t.status, message: t.message })
          if (t.status === 'PRINTED' || tries > 40) clearInterval(timer.current)
        } catch {
          clearInterval(timer.current)
        }
      }, 2000)
    } catch (e) {
      setError(e.message)
    }
  }

  async function answer(ok) {
    try {
      await confirmTestPrint(ok)
      await reload()
      if (ok) toast.ok('Printer confirmed')
      else setTest(null)
    } catch (e) {
      setError(e.message)
    }
  }

  const origin = typeof window !== 'undefined' ? window.location.origin : ''
  return (
    <div className="al-step-body">
      <h2>Your label printer</h2>
      <p className="muted">Labels print on the computer next to your printer, using a small Tamqor print app. It only connects out to Tamqor, so nothing on your network needs opening.</p>
      {error && <div className="alert error" role="alert">{error}</div>}

      <div className="card">
        <h3>1. Install the print app</h3>
        <p className="muted">On the packing-desk computer (Windows or Mac) that has your printer. We send you the installer and help with the first setup.</p>
        <div className="al-actions"><button type="button" onClick={() => setAsking(true)}>Get the installer</button></div>
      </div>

      <div className="card">
        <h3>2. Connect it to your account</h3>
        {list.length === 0 && !fresh && <p className="muted">Create a client ID and secret for the print app. You paste them into the app once.</p>}
        {fresh && (
          <div className="al-secret" role="status">
            <p><b>Copy these now.</b> The secret is shown only once.</p>
            <pre>{`server=${origin}\nclient.id=${fresh.clientId}\nclient.secret=${fresh.clientSecret}`}</pre>
            <button type="button" onClick={() => navigator.clipboard?.writeText(`server=${origin}\nclient.id=${fresh.clientId}\nclient.secret=${fresh.clientSecret}`).then(() => toast.ok('Copied'))}>Copy</button>
            <p className="muted small">Save them in a file called <code>tamqor-printer.properties</code> next to the print app.</p>
          </div>
        )}
        {list.length > 0 && (
          <ul className="al-agents">
            {list.map((a) => (
              <li key={a.id}>
                <span className={`al-dot ${a.online ? 'on' : ''}`} aria-hidden />
                <div><b>{a.hostname || a.name}</b><span className="muted small">{a.online ? 'Online' : a.lastSeenAt ? 'Offline' : 'Waiting for the app to connect'} · client {a.clientId}</span></div>
                <button type="button" className="ghost" onClick={() => remove(a.id)}>Remove</button>
              </li>
            ))}
          </ul>
        )}
        <div className="al-actions"><button type="button" onClick={create}>{list.length ? 'Add another print app' : 'Create client ID and secret'}</button></div>
      </div>

      <div className="card">
        <h3>3. Printer and label size</h3>
        <div className="form-grid">
          <label>
            Printer
            {printers.length ? (
              <select value={printer} onChange={(e) => setPrinter(e.target.value)}>
                <option value="">Choose…</option>
                {printers.map((p) => <option key={p} value={p}>{p}</option>)}
              </select>
            ) : (
              <input value={printer} onChange={(e) => setPrinter(e.target.value)} placeholder="Part of the printer name, e.g. TSC" />
            )}
            <span className="muted small">{printers.length ? 'Printers found on your computer.' : 'Shown here once the print app is online.'}</span>
          </label>
          <label>
            Label size
            <select value={size} onChange={(e) => setSize(e.target.value)}>
              {LABEL_SIZES.map((s) => <option key={s.id} value={s.id}>{s.label}</option>)}
            </select>
          </label>
        </div>
        <div className="al-actions">
          <button type="button" disabled={!online} onClick={printTest}>Print a test label</button>
          {!online && <span className="muted small">Available once the print app is online.</span>}
        </div>
        {test && test.status !== 'PRINTED' && <p className="muted" role="status">Sent to your printer… {test.message}</p>}
        {test && test.status === 'PRINTED' && !settings.testPrintOk && (
          <div className="al-ask" role="status">
            <b>Did it print straight and readable?</b>
            <button type="button" className="primary" onClick={() => answer(true)}>Yes</button>
            <button type="button" onClick={() => answer(false)}>No, help me fix it</button>
          </div>
        )}
        {settings.testPrintOk && <p className="al-okline">✓ Printer confirmed</p>}
        {test === null && !settings.testPrintOk && online && <p className="muted small">If a test label looked wrong, check the label size and that the printer’s paper roll matches it, then print again.</p>}
      </div>

      <div className="al-nav">
        <button type="button" onClick={onBack}>Back</button>
        <button type="button" className="primary" onClick={async () => { await saveChoice().catch((e) => setError(e.message)); onNext() }} disabled={list.length === 0}>Save and continue</button>
      </div>

      {asking && (
        <EnquiryDialog kind="AUTOMATION" profile={profile} onClose={() => setAsking(false)} onSent={(phone) => { setAsking(false); toast.ok(`Thank you. We will call you on ${phone}.`) }} />
      )}
    </div>
  )
}
