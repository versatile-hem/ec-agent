// "Try it": a public three-step walk-through. 1) add a SKU, 2) pick the Flipkart and Meesho reports, 3) see the profit.
// Steps 1 and 2 are free and stay in this browser tab (the files are never uploaded). Step 3, and every item in it,
// is behind a login or a new account, so the visitor sees the shape of the answer before signing up.
import { useEffect, useMemo, useRef, useState } from 'react'
import { money, money2, pct } from '../format'
import { sampleMonths, sampleReport } from '../sample/sampleData'
import SiteFooter from './SiteFooter'
import SiteHeader from './SiteHeader'
import { go } from './route'
import { startLabel, useSignupMode } from './signup'
import { extOf, FILE_SLOTS, fileOk, furthestStep, skuValid, unitCost } from './trySteps'

const DRAFT = 'tamqor_try'
const STEPS = ['Add a SKU', 'Upload your reports', 'See your profit']
const blank = () => ({ id: Math.random().toString(36).slice(2), name: '', price: '', gstRate: '18', packing: '', claimGst: true })

const kb = (n) => (n < 1024 * 1024 ? `${Math.max(1, Math.round(n / 1024))} KB` : `${(n / 1024 / 1024).toFixed(1)} MB`)

function readDraft() {
  try {
    const d = JSON.parse(sessionStorage.getItem(DRAFT) || '{}')
    return { skus: Array.isArray(d.skus) && d.skus.length ? d.skus : [blank()], files: d.files || {} }
  } catch {
    return { skus: [blank()], files: {} }
  }
}

function SkuStep({ skus, setSkus }) {
  const set = (id, patch) => setSkus(skus.map((s) => (s.id === id ? { ...s, ...patch } : s)))
  return (
    <div className="try-pane">
      <h2>Add a product you sell</h2>
      <p className="muted">Tell us what it costs you. Tamqor adds this to every month’s profit sum, so you enter it once.</p>
      {skus.map((s, i) => {
        const cost = unitCost(s)
        return (
          <div key={s.id} className="card try-sku">
            <div className="try-sku-head">
              <b>Product {i + 1}</b>
              {skus.length > 1 && (
                <button type="button" className="ghost small" onClick={() => setSkus(skus.filter((x) => x.id !== s.id))}>Remove</button>
              )}
            </div>
            <div className="form-grid">
              <label>
                Product name or SKU
                <input value={s.name} onChange={(e) => set(s.id, { name: e.target.value })} placeholder="Socket cover, pack of 12" />
              </label>
              <label>
                What you pay your supplier (₹ per unit)
                <input inputMode="decimal" value={s.price} onChange={(e) => set(s.id, { price: e.target.value })} placeholder="129" />
              </label>
              <label>
                GST on that purchase (%)
                <input inputMode="decimal" value={s.gstRate} onChange={(e) => set(s.id, { gstRate: e.target.value })} />
              </label>
              <label>
                Packing and transport (₹ per unit)
                <input inputMode="decimal" value={s.packing} onChange={(e) => set(s.id, { packing: e.target.value })} placeholder="11" />
              </label>
            </div>
            <label className="try-check">
              <input type="checkbox" checked={s.claimGst} onChange={(e) => set(s.id, { claimGst: e.target.checked })} />
              I can claim the GST on my purchases back
            </label>
            <p className="try-cost">
              Your cost per unit: <b>{money2(cost)}</b>{' '}
              <span className="muted small">{s.claimGst ? '(price + packing; the GST you claim back is not a cost)' : '(price + GST + packing)'}</span>
            </p>
          </div>
        )
      })}
      <button type="button" onClick={() => setSkus([...skus, blank()])}>+ Add another product</button>
    </div>
  )
}

function FilesStep({ files, setFiles }) {
  const [errors, setErrors] = useState({})
  const pick = (slot, file) => {
    if (!file) return
    if (!fileOk(slot, file.name)) {
      setErrors((e) => ({ ...e, [slot.id]: `This one needs a .${slot.accept.join(' or .')} file, not .${extOf(file.name) || 'unknown'}.` }))
      return
    }
    setErrors((e) => ({ ...e, [slot.id]: '' }))
    setFiles({ ...files, [slot.id]: { name: file.name, size: file.size } })
  }
  const clear = (id) => {
    const next = { ...files }
    delete next[id]
    setFiles(next)
  }
  return (
    <div className="try-pane">
      <h2>Pick the reports you already download</h2>
      <p className="muted">Add one or more. Your files stay in this browser. They are not sent anywhere until you have an account.</p>
      <div className="try-slots">
        {FILE_SLOTS.map((slot) => {
          const f = files[slot.id]
          return (
            <div key={slot.id} className={`card try-slot ${f ? 'has' : ''}`}>
              <span className="status">{slot.channel}</span>
              <b>{slot.label}</b>
              <span className="muted small">{slot.hint}</span>
              {f ? (
                <div className="try-file">
                  <span>✓ {f.name} <span className="muted small">({kb(f.size)})</span></span>
                  <button type="button" className="ghost small" onClick={() => clear(slot.id)}>Remove</button>
                </div>
              ) : (
                <label className="btn try-pick">
                  Choose file
                  <input type="file" accept={slot.accept.map((a) => `.${a}`).join(',')} onChange={(e) => pick(slot, e.target.files?.[0])} hidden />
                </label>
              )}
              {errors[slot.id] && <span className="alert error small" role="alert">{errors[slot.id]}</span>}
            </div>
          )
        })}
      </div>
    </div>
  )
}

/** The projected numbers, blurred, with a sign-in wall on top. Clicking anything in it asks for an account. */
function ProfitStep({ skus, files, signedIn, ask }) {
  const { inviteOnly } = useSignupMode()
  const r = useMemo(() => sampleReport(sampleMonths()[0]), [])
  const s = r.summary
  const kpis = [
    ['Net revenue', money(s.salesAmount - s.outputGst)],
    ['Net profit', money(s.profit)],
    ['Net margin', pct((s.profit / (s.salesAmount - s.outputGst)) * 100)],
    ['Units sold', String(s.netUnits)],
  ]
  const rows = r.products.slice(0, 4)
  const mine = skus.filter(skuValid)
  return (
    <div className="try-pane">
      <h2>Your profit is ready to project</h2>
      <p className="muted">
        {mine.length} product{mine.length === 1 ? '' : 's'} and {Object.keys(files).length} report{Object.keys(files).length === 1 ? '' : 's'} added.
        {signedIn ? ' Upload them in the app to see your numbers.' : ' Create a free account to see what you really earn, per listing and per product.'}
      </p>
      <div className="try-gate-wrap">
        <div className="try-blur" aria-hidden={!signedIn} onClickCapture={(e) => { if (!signedIn) { e.preventDefault(); e.stopPropagation(); ask() } }}>
          <div className="try-kpis">
            {kpis.map(([k, v]) => (
              <button type="button" key={k} className="card try-kpi" tabIndex={signedIn ? 0 : -1}>
                <span className="muted small">{k}</span>
                <b>{v}</b>
              </button>
            ))}
          </div>
          <table className="try-table">
            <thead><tr><th className="left">Product</th><th>Units</th><th>Profit</th></tr></thead>
            <tbody>
              {rows.map((p) => (
                <tr key={p.itemSku} onClick={() => !signedIn && ask()}>
                  <td className="left">{p.itemName}</td>
                  <td>{p.unitsSold}</td>
                  <td className={p.profit < 0 ? 'neg strong' : 'strong'}>{money(p.profit)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
        {!signedIn && (
          <div className="try-wall card" role="dialog" aria-label="Create an account to see your profit">
            <b>Sign in to see your numbers</b>
            <p className="muted small">The figures behind this are samples. Your real ones appear after you create a free account and upload your reports. It takes one click with Google.</p>
            <div className="try-wall-actions">
              <button type="button" className="primary" onClick={() => ask('register')}>{inviteOnly ? 'Request access' : 'Create free account'}</button>
              <button type="button" onClick={() => ask('login')}>Log in</button>
            </div>
          </div>
        )}
      </div>
      {signedIn && (
        <p><button type="button" className="primary" onClick={() => go('/app/upload')}>Upload your reports in the app</button></p>
      )}
    </div>
  )
}

export default function Try({ theme, onToggleTheme, signedIn }) {
  const { inviteOnly } = useSignupMode()
  const [draft] = useState(readDraft)
  const [skus, setSkus] = useState(draft.skus)
  const [files, setFiles] = useState(draft.files)
  const [step, setStep] = useState(1)
  const [gate, setGate] = useState(false)
  const dlg = useRef(null)
  const reach = furthestStep(skus, files)

  useEffect(() => {
    document.title = 'Try it · Tamqor'
    window.scrollTo(0, 0)
  }, [])
  useEffect(() => {
    sessionStorage.setItem(DRAFT, JSON.stringify({ skus, files }))
  }, [skus, files])
  useEffect(() => {
    const d = dlg.current
    if (gate && d && !d.open) d.showModal()
  }, [gate])

  const toHome = (id) => {
    go('/')
    setTimeout(() => document.getElementById(id)?.scrollIntoView({ behavior: 'smooth', block: 'start' }), 60)
  }
  // 'register' or 'login' goes straight there; with no argument the sign-in prompt opens
  const ask = (to) => {
    if (to === 'login') go('/login')
    else if (to === 'register') go(inviteOnly ? '/contact' : '/register')
    else setGate(true)
  }
  const next = () => setStep((s) => Math.min(3, s + 1))
  const canNext = step === 1 ? reach >= 2 : step === 2 ? reach >= 3 : false

  return (
    <div className="site">
      <SiteHeader theme={theme} onToggleTheme={onToggleTheme} signedIn={signedIn} onScroll={toHome} />
      <main className="try">
        <h1>See what Tamqor does with your own numbers</h1>
        <p className="lead try-lead">Three steps, about two minutes. The first two need no account.</p>

        <ol className="try-stepper" aria-label="Steps">
          {STEPS.map((label, i) => {
            const n = i + 1
            const reachable = n === 1 || n <= reach || n === step
            return (
              <li key={label} className={`${n === step ? 'now' : ''} ${n < step ? 'done' : ''}`}>
                <button type="button" disabled={!reachable} onClick={() => setStep(n)} aria-current={n === step ? 'step' : undefined}>
                  <span className="try-n">{n < step ? '✓' : n}</span>
                  <span>{label}</span>
                  {n === 3 && !signedIn && <span className="try-lock" title="Needs an account">🔒</span>}
                </button>
              </li>
            )
          })}
        </ol>

        {step === 1 && <SkuStep skus={skus} setSkus={setSkus} />}
        {step === 2 && <FilesStep files={files} setFiles={setFiles} />}
        {step === 3 && <ProfitStep skus={skus} files={files} signedIn={signedIn} ask={ask} />}

        <div className="try-nav">
          {step > 1 && <button type="button" onClick={() => setStep(step - 1)}>Back</button>}
          {step < 3 && (
            <button type="button" className="primary" disabled={!canNext} onClick={next}>
              {step === 2 ? 'Project my profit' : 'Next'}
            </button>
          )}
          {step < 3 && !canNext && (
            <span className="muted small">{step === 1 ? 'Add a name and a price to continue.' : 'Choose at least one report to continue.'}</span>
          )}
        </div>
      </main>

      {gate && (
        <dialog ref={dlg} className="dialog" onClose={() => setGate(false)} onClick={(e) => e.target === dlg.current && setGate(false)} aria-labelledby="try-gate-title">
          <div className="dialog-body">
            <header className="dialog-head">
              <div>
                <h2 id="try-gate-title">{inviteOnly ? 'Request access to see this' : 'Create a free account to open this'}</h2>
                <p className="muted small">Your profit figures, and everything behind them, are shown once you are signed in. Creating an account takes one click with Google.</p>
              </div>
              <button type="button" className="ghost" onClick={() => setGate(false)} aria-label="Close">✕</button>
            </header>
            <div className="try-wall-actions">
              <button type="button" className="primary" onClick={() => ask('register')}>{startLabel(inviteOnly, 'Create free account')}</button>
              <button type="button" onClick={() => ask('login')}>Log in</button>
            </div>
          </div>
        </dialog>
      )}
      <SiteFooter />
    </div>
  )
}
