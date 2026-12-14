import { Fragment, useEffect, useMemo, useState } from 'react'
import { getCosts, getMappings, getReport } from '../../api'
import { money, money2, num, tone } from '../../format'
import { Channel } from '../Badges'
import InfoTip from '../InfoTip'
import MapDialog, { UnmappedPill } from '../MapDialog'
import ProductForm from '../ProductForm'
import { GLOSSARY } from '../../glossary'
import { EmptyState, Loading } from '../Wedges'
import { ChevronIcon } from '../Icons'

/** Every product with the channel listings mapped to it, plus how each sold in the chosen month. */
export default function ProductsPage({ month, refreshKey, onChanged }) {
  const [raw, setRaw] = useState(null)
  const [error, setError] = useState('')
  const [q, setQ] = useState('')
  const [open, setOpen] = useState(() => new Set())
  const [sort, setSort] = useState({ key: 'profit', dir: 'desc' })
  const [mapTarget, setMapTarget] = useState(null)
  const [form, setForm] = useState(null) // null = closed, {} = add, {product} = edit

  useEffect(() => {
    let live = true
    setError('')
    Promise.all([getCosts(), getMappings(), getReport(month)])
      .then(([costs, mappings, report]) => live && setRaw({ costs, mappings, report }))
      .catch((e) => live && setError(e.message))
    return () => {
      live = false
    }
  }, [month, refreshKey])

  const data = useMemo(() => {
    if (!raw) return null
    const latest = new Map()
    for (const c of raw.costs) {
      const cur = latest.get(c.itemSku)
      if (!cur || c.effectiveFrom > cur.effectiveFrom) latest.set(c.itemSku, c)
    }
    const perf = new Map(raw.report.listings.map((l) => [`${l.channel}|${l.channelSku}`, l]))
    const prods = new Map()
    const ensure = (sku) => {
      if (!prods.has(sku)) {
        const c = latest.get(sku)
        prods.set(sku, {
          itemSku: sku,
          itemName: c?.itemName || sku,
          costPrice: c?.costPrice ?? null,
          saleGstRate: c?.saleGstRate ?? null,
          listings: [],
        })
      }
      return prods.get(sku)
    }
    for (const sku of latest.keys()) ensure(sku)
    for (const m of raw.mappings) {
      const l = perf.get(`${m.channel}|${m.channelSku}`)
      ensure(m.itemSku).listings.push({
        channel: m.channel,
        channelSku: m.channelSku,
        qty: Number(m.qty),
        netUnits: l?.netUnits ?? 0,
        salesAmount: l?.salesAmount ?? 0,
        ads: l?.ads ?? 0,
        profit: l?.profit ?? 0,
      })
    }
    const products = [...prods.values()].map((p) => ({
      ...p,
      listingCount: p.listings.length,
      netUnits: p.listings.reduce((a, l) => a + l.netUnits, 0),
      sales: p.listings.reduce((a, l) => a + l.salesAmount, 0),
      profit: p.listings.reduce((a, l) => a + l.profit, 0),
    }))
    const unmapped = raw.report.listings.filter((l) => l.mappingSource === 'UNMAPPED' && (l.netUnits > 0 || l.salesAmount > 0))
    return { products, unmapped, mappedListings: raw.mappings.length }
  }, [raw])

  const rows = useMemo(() => {
    if (!data) return []
    const needle = q.trim().toLowerCase()
    const list = data.products.filter(
      (p) =>
        !needle ||
        p.itemSku.toLowerCase().includes(needle) ||
        p.itemName.toLowerCase().includes(needle) ||
        p.listings.some((l) => l.channelSku.toLowerCase().includes(needle)),
    )
    const { key, dir } = sort
    return list.sort((a, b) => {
      const x = a[key] ?? -Infinity
      const y = b[key] ?? -Infinity
      const c = typeof x === 'number' ? x - y : String(x).localeCompare(String(y))
      return dir === 'asc' ? c : -c
    })
  }, [data, q, sort])

  if (error) return <div className="alert error">{error}</div>
  if (!data) return <Loading text="Loading products" />

  const toggle = (sku) =>
    setOpen((s) => {
      const n = new Set(s)
      if (n.has(sku)) n.delete(sku)
      else n.add(sku)
      return n
    })
  const th = (key, label, left) => (
    <th className={left ? 'left' : ''} onClick={() => setSort((s) => ({ key, dir: s.key === key && s.dir === 'desc' ? 'asc' : 'desc' }))}>
      {label}
      <InfoTip text={GLOSSARY[key]} label={label} />
      {sort.key === key ? (sort.dir === 'asc' ? ' ▲' : ' ▼') : ''}
    </th>
  )

  return (
    <>
      <div className="stats">
        <div className="stat"><span>Products</span><b>{num(data.products.length)}</b></div>
        <div className="stat"><span>Mapped listings</span><b>{num(data.mappedListings)}</b></div>
        <div className="stat"><span>Unmapped, sold in {month}</span><b className={data.unmapped.length ? 'warn-text' : ''}>{num(data.unmapped.length)}</b></div>
      </div>

      <div className="card flush">
        <div className="card-head">
          <h3>Products and their listings</h3>
          <div className="head-actions">
            <input placeholder="Search product or listing" value={q} onChange={(e) => setQ(e.target.value)} />
            <button type="button" className="primary" onClick={() => setForm({})}>+ Add product</button>
          </div>
        </div>
        <div className="table-wrap tall">
          <table>
            <thead>
              <tr>
                <th className="narrow" />
                {th('itemSku', 'Product', true)}
                {th('costPrice', 'Cost / unit')}
                {th('saleGstRate', 'Sale GST')}
                {th('listingCount', 'Listings')}
                {th('netUnits', `Net units (${month})`)}
                {th('sales', 'Sales')}
                {th('profit', 'Profit')}
                <th className="narrow" />
              </tr>
            </thead>
            <tbody>
              {rows.length === 0 && (
                <tr><td colSpan={9} className="empty"><EmptyState title="No products found" text="Try a different search." /></td></tr>
              )}
              {rows.map((p) => (
                <Fragment key={p.itemSku}>
                  <tr className="clickable" onClick={() => toggle(p.itemSku)}>
                    <td className="narrow"><ChevronIcon open={open.has(p.itemSku)} /></td>
                    <td className="left">
                      <div className="strong">{p.itemSku}</div>
                      {p.itemName !== p.itemSku && <div className="muted small">{p.itemName}</div>}
                    </td>
                    <td>{p.costPrice == null ? <span className="chip warn">no cost</span> : money2(p.costPrice)}</td>
                    <td>{p.saleGstRate == null ? '–' : `${p.saleGstRate}%`}</td>
                    <td>{p.listingCount}</td>
                    <td>{num(p.netUnits)}</td>
                    <td>{money(p.sales)}</td>
                    <td><b className={tone(p.profit)}>{money(p.profit)}</b></td>
                    <td className="narrow">
                      <button type="button" className="ghost" onClick={(e) => { e.stopPropagation(); setForm({ product: p }) }} aria-label={`Edit ${p.itemSku}`}>Edit</button>
                    </td>
                  </tr>
                  {open.has(p.itemSku) && (
                    <tr className="nested-row">
                      <td />
                      <td colSpan={8} className="nested">
                        {p.listings.length === 0 ? (
                          <span className="muted">No listings mapped to this product yet.</span>
                        ) : (
                          <table className="inner">
                            <thead>
                              <tr>
                                <th className="left">Channel</th>
                                <th className="left">Listing</th>
                                <th>Qty per sale</th>
                                <th>Net units</th>
                                <th>Sales</th>
                                <th>Ads</th>
                                <th>Profit</th>
                              </tr>
                            </thead>
                            <tbody>
                              {[...p.listings].sort((a, b) => b.netUnits - a.netUnits).map((l) => (
                                <tr key={`${l.channel}|${l.channelSku}`} className={l.netUnits === 0 ? 'dim' : ''}>
                                  <td className="left"><Channel channel={l.channel} /></td>
                                  <td className="left">{l.channelSku}</td>
                                  <td>{l.qty}</td>
                                  <td>{num(l.netUnits)}</td>
                                  <td>{money(l.salesAmount)}</td>
                                  <td>{money(l.ads)}</td>
                                  <td><b className={tone(l.profit)}>{money(l.profit)}</b></td>
                                </tr>
                              ))}
                            </tbody>
                          </table>
                        )}
                      </td>
                    </tr>
                  )}
                </Fragment>
              ))}
            </tbody>
          </table>
        </div>
      </div>

      {data.unmapped.length > 0 && (
        <div className="card flush">
          <div className="card-head">
            <h3>Listings not mapped to a product ({data.unmapped.length})</h3>
            <span className="muted small">They sold in {month} but have no cost yet, so their profit is overstated.</span>
          </div>
          <div className="table-wrap tall">
            <table>
              <thead>
                <tr>
                  <th className="left">Channel</th>
                  <th className="left">Listing</th>
                  <th className="left">Title</th>
                  <th>Net units</th>
                  <th>Sales</th>
                  <th className="left">Product</th>
                </tr>
              </thead>
              <tbody>
                {[...data.unmapped].sort((a, b) => b.netUnits - a.netUnits).map((l) => (
                  <tr key={`${l.channel}|${l.channelSku}`}>
                    <td className="left"><Channel channel={l.channel} /></td>
                    <td className="left">{l.channelSku}</td>
                    <td className="left muted trunc">{l.title || '–'}</td>
                    <td>{num(l.netUnits)}</td>
                    <td>{money(l.salesAmount)}</td>
                    <td className="left"><UnmappedPill onClick={() => setMapTarget(l)} /></td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
        </div>
      )}
      {form && <ProductForm product={form.product} onClose={() => setForm(null)} onSaved={() => onChanged?.()} />}
      {mapTarget && <MapDialog listing={mapTarget} onClose={() => setMapTarget(null)} onSaved={() => onChanged?.()} />}
    </>
  )
}
