import { useEffect, useRef, useState } from 'react'
import { checkLabelsNow, deleteLabelProduct, downloadLabelTemplate, getLabelProducts, importLabelProducts, saveLabelProduct, saveLabelSettings } from '../../api'
import useLoad from '../../autolabel/useLoad'
import { useToast } from '../toastContext'

const PRODUCT_STATUS = {
  READY: ['Ready', 'ok'], READY_CUSTOM: ['Ready · custom', 'ok'], NEEDS_BOX: ['Needs box size', 'warn'], NEEDS_GST: ['Needs GST', 'warn'], HELD: ['Held – pack by hand', 'soft'],
}

const num = (v) => (v === '' || v == null ? null : Number(v))
const txt = (v) => (v == null ? '' : String(v))

/** Step 2: one default box and GST for every product, and exceptions per product (own box, different GST, pack by hand). */
export default function StepBoxes({ settings, reload, onNext, onBack }) {
  const toast = useToast()
  const [def, setDef] = useState({ defLength: txt(settings.defLength), defBreadth: txt(settings.defBreadth), defHeight: txt(settings.defHeight), defWeightKg: txt(settings.defWeightKg), defGst: txt(settings.defGst) })
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const [looking, setLooking] = useState(true)
  const products = useLoad(getLabelProducts)
  const fileRef = useRef(null)

  // Look at the waiting orders once (read-only), so their product codes appear in the table below.
  useEffect(() => {
    let live = true
    checkLabelsNow().catch(() => {}).finally(() => {
      if (live) {
        setLooking(false)
        products.reload()
      }
    })
    return () => { live = false }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  const defOk = ['defLength', 'defBreadth', 'defHeight', 'defWeightKg', 'defGst'].every((k) => def[k] !== '' && Number(def[k]) >= 0)

  async function saveDefaults() {
    setBusy(true)
    setError('')
    try {
      await saveLabelSettings({ defLength: num(def.defLength), defBreadth: num(def.defBreadth), defHeight: num(def.defHeight), defWeightKg: num(def.defWeightKg), defGst: num(def.defGst) })
      await reload()
      await products.reload()
      toast.ok('Defaults saved')
      return true
    } catch (e) {
      setError(e.message)
      return false
    } finally {
      setBusy(false)
    }
  }

  async function onImport(e) {
    const file = e.target.files?.[0]
    e.target.value = ''
    if (!file) return
    try {
      const r = await importLabelProducts(file)
      toast.ok(`${r.saved} product${r.saved === 1 ? '' : 's'} saved${r.problems.length ? `, ${r.problems.length} row(s) skipped` : ''}`)
      if (r.problems.length) setError(r.problems.join(' · '))
      await products.reload()
    } catch (err) {
      setError(err.message)
    }
  }

  return (
    <div className="al-step-body">
      <h2>Box size and GST</h2>
      <p className="muted">Flipkart needs a box size, weight and GST % to pack an order. Set one default for all products, then add exceptions below.</p>
      {error && <div className="alert error" role="alert">{error}</div>}

      <div className="card">
        <h3>Default for every product</h3>
        <div className="form-grid al-box">
          <label>Length (cm)<input type="number" min="0" step="0.1" value={def.defLength} onChange={(e) => setDef({ ...def, defLength: e.target.value })} /></label>
          <label>Breadth (cm)<input type="number" min="0" step="0.1" value={def.defBreadth} onChange={(e) => setDef({ ...def, defBreadth: e.target.value })} /></label>
          <label>Height (cm)<input type="number" min="0" step="0.1" value={def.defHeight} onChange={(e) => setDef({ ...def, defHeight: e.target.value })} /></label>
          <label>Weight (kg)<input type="number" min="0" step="0.01" value={def.defWeightKg} onChange={(e) => setDef({ ...def, defWeightKg: e.target.value })} /></label>
          <label>GST % on sale<input type="number" min="0" max="40" step="0.5" value={def.defGst} onChange={(e) => setDef({ ...def, defGst: e.target.value })} /></label>
        </div>
        <button type="button" onClick={saveDefaults} disabled={busy || !defOk}>Save defaults</button>
      </div>

      <div className="card">
        <div className="al-head">
          <h3>Your products</h3>
          <div className="al-actions">
            <button type="button" onClick={() => fileRef.current?.click()}>Import CSV</button>
            <button type="button" onClick={() => downloadLabelTemplate().catch((e) => setError(e.message))}>Download template</button>
            <input ref={fileRef} type="file" accept=".csv,text/csv" hidden onChange={onImport} />
          </div>
        </div>
        {looking ? <p className="muted">Looking at your waiting orders…</p> : null}
        {products.error && <p className="alert error">{products.error}</p>}
        {products.data && products.data.length === 0 && !looking && (
          <p className="muted">No products yet. They appear here once Flipkart has orders waiting, or add them with the CSV template. Your defaults above are used for all of them.</p>
        )}
        {products.data && products.data.length > 0 && (
          <div className="table-wrap">
            <table className="data al-products">
              <thead><tr><th>Flipkart SKU</th><th>L</th><th>B</th><th>H</th><th>kg</th><th>GST %</th><th>Pack by hand</th><th>Status</th><th /></tr></thead>
              <tbody>
                {products.data.map((p) => <ProductRow key={p.sku} p={p} onSaved={products.reload} onError={setError} />)}
              </tbody>
            </table>
          </div>
        )}
        <p className="muted small">Leave a box blank to use your default. A product marked “pack by hand” is never packed by Tamqor, so you can pack it yourself.</p>
      </div>

      <div className="al-nav">
        <button type="button" onClick={onBack}>Back</button>
        <button type="button" className="primary" disabled={busy || !defOk} onClick={async () => { if (await saveDefaults()) onNext() }}>Save and continue</button>
      </div>
    </div>
  )
}

function ProductRow({ p, onSaved, onError }) {
  const [v, setV] = useState({ length: txt(p.length), breadth: txt(p.breadth), height: txt(p.height), weightKg: txt(p.weightKg), gst: txt(p.gst), hold: !!p.hold })
  const dirty = ['length', 'breadth', 'height', 'weightKg', 'gst'].some((k) => v[k] !== txt(p[k])) || v.hold !== !!p.hold
  const [label, tone] = PRODUCT_STATUS[p.status] || ['', 'soft']
  const set = (k) => (e) => setV({ ...v, [k]: e.target.type === 'checkbox' ? e.target.checked : e.target.value })
  async function save() {
    try {
      await saveLabelProduct({ sku: p.sku, length: num(v.length), breadth: num(v.breadth), height: num(v.height), weightKg: num(v.weightKg), gst: num(v.gst), hold: v.hold })
      onSaved()
    } catch (e) {
      onError(e.message)
    }
  }
  async function remove() {
    try {
      await deleteLabelProduct(p.sku)
      onSaved()
    } catch (e) {
      onError(e.message)
    }
  }
  return (
    <tr>
      <td><code>{p.sku}</code></td>
      {['length', 'breadth', 'height', 'weightKg', 'gst'].map((k) => (
        <td key={k}><input className="qty" type="number" min="0" step="0.01" value={v[k]} onChange={set(k)} aria-label={`${k} for ${p.sku}`} /></td>
      ))}
      <td><input type="checkbox" checked={v.hold} onChange={set('hold')} aria-label={`Pack ${p.sku} by hand`} /></td>
      <td><span className={`al-pill ${tone}`}>{label}</span></td>
      <td className="row-actions">
        <button type="button" disabled={!dirty} onClick={save}>Save</button>
        {p.saved && <button type="button" className="ghost" onClick={remove} aria-label={`Remove ${p.sku}`}>✕</button>}
      </td>
    </tr>
  )
}
