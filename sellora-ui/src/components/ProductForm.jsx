import { useEffect, useRef, useState } from 'react'
import { setCost } from '../api'
import { money2 } from '../format'

const r2 = (n) => Math.round(n * 100) / 100

/**
 * Add a product, or change one (product = the existing cost row).
 * Cost per unit = pieces × price per piece (+ the purchase GST when you can't claim it) + packing.
 */
export default function ProductForm({ product, onClose, onSaved }) {
  const editing = !!product
  const ref = useRef(null)
  const [sku, setSku] = useState(product?.itemSku || '')
  const [name, setName] = useState(product?.itemName && product.itemName !== product.itemSku ? product.itemName : '')
  // The table keeps only the final cost, so an edit starts from it as the price with no packing.
  const [pieces, setPieces] = useState('1')
  const [price, setPrice] = useState(editing ? String(product.costPrice ?? '') : '')
  const [packing, setPacking] = useState(editing ? '0' : '')
  const [buyGst, setBuyGst] = useState('18')
  const [claim, setClaim] = useState(true)
  const [saleGst, setSaleGst] = useState(product?.saleGstRate != null ? String(Number(product.saleGstRate)) : '18')
  const [from, setFrom] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')

  useEffect(() => {
    const d = ref.current
    if (d && !d.open) d.showModal()
  }, [])

  const n = (v) => (v === '' || v == null ? NaN : Number(v))
  const piecesN = n(pieces), priceN = n(price), packN = packing === '' ? 0 : n(packing)
  const buyN = n(buyGst), saleN = n(saleGst)
  const base = piecesN * priceN
  const gstCost = claim ? 0 : base * (buyN / 100)
  const cost = r2(base + gstCost + packN)
  const valid =
    sku.trim() !== '' && piecesN > 0 && priceN >= 0 && packN >= 0 && Number.isFinite(saleN) && saleN >= 0 && (claim || (buyN >= 0 && Number.isFinite(buyN))) && Number.isFinite(cost)

  async function save() {
    setBusy(true)
    setError('')
    try {
      await setCost({ itemSku: sku.trim(), itemName: name.trim() || sku.trim(), costPrice: cost, saleGstRate: saleN, effectiveFrom: from })
      onSaved(sku.trim())
      onClose()
    } catch (e) {
      setError(e.message)
      setBusy(false)
    }
  }

  return (
    <dialog ref={ref} className="dialog" onClose={onClose} onClick={(e) => e.target === ref.current && onClose()} aria-labelledby="pf-title">
      <div className="dialog-body">
        <header className="dialog-head">
          <div>
            <h2 id="pf-title">{editing ? `Edit ${product.itemSku}` : 'Add a product'}</h2>
            <p className="muted small">Enter what you pay. Tamqor works out the cost per unit that goes into your profit.</p>
          </div>
          <button type="button" className="ghost" onClick={onClose} aria-label="Close">✕</button>
        </header>

        <div className="form-grid">
          <label>
            Product code
            <input value={sku} onChange={(e) => setSku(e.target.value)} disabled={editing} placeholder="EK_SOCKET_COVER_P12" autoFocus={!editing} />
          </label>
          <label>
            Name (optional)
            <input value={name} onChange={(e) => setName(e.target.value)} placeholder="Electric socket cover, pack of 12" />
          </label>
          <label>
            Pieces in one pack
            <input type="number" min="1" step="1" value={pieces} onChange={(e) => setPieces(e.target.value)} />
          </label>
          <label>
            Price per piece, before GST (₹)
            <input type="number" min="0" step="0.01" value={price} onChange={(e) => setPrice(e.target.value)} placeholder="22" autoFocus={editing} />
          </label>
          <label>
            Packing per pack (₹)
            <input type="number" min="0" step="0.01" value={packing} onChange={(e) => setPacking(e.target.value)} placeholder="4" />
          </label>
          <label>
            GST you charge customers (%)
            <input type="number" min="0" step="0.5" value={saleGst} onChange={(e) => setSaleGst(e.target.value)} />
          </label>
        </div>

        <div className="form-row">
          <label className="check">
            <input type="checkbox" checked={claim} onChange={(e) => setClaim(e.target.checked)} />
            I claim back the GST I pay on purchase
          </label>
          {!claim && (
            <label className="inline">
              Purchase GST (%)
              <input type="number" min="0" step="0.5" value={buyGst} onChange={(e) => setBuyGst(e.target.value)} className="qty" />
            </label>
          )}
        </div>

        <label>
          Applies from (optional)
          <input type="date" value={from} onChange={(e) => setFrom(e.target.value)} />
          <span className="muted small">Leave empty for every month. Set a date when the price changed from then on.</span>
        </label>

        <div className="cost-sum" aria-live="polite">
          <div>
            <span className="muted small">Cost per unit</span>
            <b>{Number.isFinite(cost) ? money2(cost) : '–'}</b>
          </div>
          <div className="muted small">
            {Number.isFinite(base) ? `${piecesN} × ${money2(priceN)} = ${money2(base)}` : 'Fill in the price'}
            {!claim && Number.isFinite(gstCost) && gstCost > 0 ? ` + GST ${money2(gstCost)}` : ''}
            {packN > 0 ? ` + packing ${money2(packN)}` : ''}
            {claim ? ' · purchase GST claimed back, so it is not a cost' : ''}
          </div>
        </div>

        {editing && (
          <p className="muted small">
            Tamqor stores only the final cost, so the price above starts as today’s {money2(product.costPrice)} with no packing. Enter the breakdown again to change it.
          </p>
        )}
        {error && <div className="alert error">{error}</div>}

        <footer className="dialog-foot">
          <button type="button" onClick={onClose}>Cancel</button>
          <button type="button" className="primary" disabled={!valid || busy} onClick={save}>
            {busy ? 'Saving…' : editing ? 'Save changes' : 'Add product'}
          </button>
        </footer>
      </div>
    </dialog>
  )
}
