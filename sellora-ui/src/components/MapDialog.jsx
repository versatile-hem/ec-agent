import { useEffect, useMemo, useRef, useState } from 'react'
import { getCosts, setMapping } from '../api'
import { money2, num } from '../format'
import { Channel } from './Badges'

/** One row per product: the cost row with the latest effective date. */
function latestPerItem(costs) {
  const byItem = new Map()
  for (const c of costs) {
    const cur = byItem.get(c.itemSku)
    if (!cur || String(c.effectiveFrom) > String(cur.effectiveFrom)) byItem.set(c.itemSku, c)
  }
  return [...byItem.values()].sort((a, b) => a.itemSku.localeCompare(b.itemSku))
}

/**
 * Map one marketplace listing to an existing product.
 * listing: { channel, channelSku, title, netUnits }. Calls onSaved() after a successful save.
 */
export default function MapDialog({ listing, onClose, onSaved }) {
  const ref = useRef(null)
  const [products, setProducts] = useState(null)
  const [q, setQ] = useState('')
  const [picked, setPicked] = useState('')
  const [qty, setQty] = useState('1')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')

  useEffect(() => {
    const d = ref.current
    if (d && !d.open) d.showModal()
  }, [])
  useEffect(() => {
    let live = true
    getCosts()
      .then((c) => live && setProducts(latestPerItem(c)))
      .catch((e) => live && setError(e.message))
    return () => {
      live = false
    }
  }, [])

  const shown = useMemo(() => {
    const needle = q.trim().toLowerCase()
    return (products || []).filter((p) => !needle || p.itemSku.toLowerCase().includes(needle) || (p.itemName || '').toLowerCase().includes(needle))
  }, [products, q])

  const qtyNum = Number(qty)
  const qtyOk = Number.isFinite(qtyNum) && qtyNum > 0

  async function save() {
    setBusy(true)
    setError('')
    try {
      await setMapping({ channel: listing.channel, channelSku: listing.channelSku, items: [{ itemSku: picked, qty: qtyNum }] })
      onSaved()
      onClose()
    } catch (e) {
      setError(e.message)
      setBusy(false)
    }
  }

  return (
    <dialog ref={ref} className="dialog" onClose={onClose} onClick={(e) => e.target === ref.current && onClose()} aria-labelledby="map-title">
      <div className="dialog-body">
        <header className="dialog-head">
          <div>
            <h2 id="map-title">Map to a product</h2>
            <p className="muted small">Tell Tamqor which product this listing sells, so it can use that product's cost and GST.</p>
          </div>
          <button type="button" className="ghost" onClick={onClose} aria-label="Close">
            ✕
          </button>
        </header>

        <div className="dialog-listing">
          <Channel channel={listing.channel} />
          <b>{listing.channelSku}</b>
          {listing.title && <span className="muted small trunc">{listing.title}</span>}
          {listing.netUnits != null && <span className="muted small">{num(listing.netUnits)} {Number(listing.netUnits) === 1 ? 'unit' : 'units'} sold this month</span>}
        </div>

        <label>
          Find a product
          <input placeholder="Search by SKU or name" value={q} onChange={(e) => setQ(e.target.value)} autoFocus />
        </label>

        <div className="pick-list" role="radiogroup" aria-label="Products">
          {!products && !error && <p className="muted small pick-empty">Loading products…</p>}
          {products && products.length === 0 && <p className="muted small pick-empty">No products yet. Add a product cost first.</p>}
          {products && products.length > 0 && shown.length === 0 && <p className="muted small pick-empty">No product matches “{q}”.</p>}
          {shown.map((p) => (
            <button
              key={p.itemSku}
              type="button"
              role="radio"
              aria-checked={picked === p.itemSku}
              className={`pick ${picked === p.itemSku ? 'on' : ''}`}
              onClick={() => setPicked(p.itemSku)}
            >
              <span className="pick-main">
                <b>{p.itemSku}</b>
                {p.itemName && p.itemName !== p.itemSku && <span className="muted small">{p.itemName}</span>}
              </span>
              <span className="muted small">
                {money2(p.costPrice)} / unit{p.saleGstRate != null ? ` · GST ${Number(p.saleGstRate)}%` : ''}
              </span>
            </button>
          ))}
        </div>

        <label>
          Units of this product in one sale of the listing
          <input type="number" min="1" step="1" value={qty} onChange={(e) => setQty(e.target.value)} className="qty" />
          <span className="muted small">Use 1 for a single item, 2 for a pack of 2, and so on.</span>
        </label>

        <p className="muted small">This applies to every month, not just this one.</p>
        {error && <div className="alert error">{error}</div>}

        <footer className="dialog-foot">
          <button type="button" onClick={onClose}>Cancel</button>
          <button type="button" className="primary" disabled={!picked || !qtyOk || busy} onClick={save}>
            {busy ? 'Saving…' : picked ? `Map to ${picked}` : 'Map to product'}
          </button>
        </footer>
      </div>
    </dialog>
  )
}

/** The clickable "unmapped" pill. */
export function UnmappedPill({ onClick }) {
  return (
    <button type="button" className="badge pill-btn" onClick={onClick} title="Map this listing to a product">
      unmapped · Map
    </button>
  )
}
