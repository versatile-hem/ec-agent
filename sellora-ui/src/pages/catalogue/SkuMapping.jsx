import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { downloadMappingTemplate, getCosts, getMappings, importMappings, setMapping } from '../../api'
import { Channel } from '../../components/Badges'
import DataTable from '../../components/DataTable'
import { DownloadIcon, PlusIcon, UploadIcon } from '../../components/Icons'
import PageGate from '../../components/PageGate'
import { useToast } from '../../components/toastContext'
import { Banner, Section } from '../../components/ui'
import { money, num } from '../../format'
import { latestPerItem } from '../../lib/products'
import { productLink } from '../../lib/links'
import { setQuery, useQueryParam } from '../../site/route'
import { refreshReports } from '../../state/reports'
import { usePageData } from '../../state/usePageData'

/** The editor that replaces a row's "mapped to" cell: one line per product, with a quantity. Several lines make a combo. */
function Editor({ draft, setDraft, products, onSave, onCancel, onRemove, busy }) {
  const [armed, setArmed] = useState(false) // removing needs a second click, so it cannot happen by accident
  const set = (i, patch) => setDraft(draft.map((it, k) => (k === i ? { ...it, ...patch } : it)))
  const valid = draft.length > 0 && draft.every((it) => it.itemSku && Number(it.qty) > 0)
  return (
    <div className="map-editor" onClick={(e) => e.stopPropagation()}>
      {draft.map((it, i) => (
        <div key={i} className="map-line">
          <select value={it.itemSku} aria-label="Product" onChange={(e) => set(i, { itemSku: e.target.value })}>
            <option value="">Choose a product…</option>
            {products.map((p) => <option key={p.itemSku} value={p.itemSku}>{p.itemSku}{p.itemName ? ` · ${p.itemName}` : ''}</option>)}
          </select>
          <span className="muted">×</span>
          <input className="qty" type="number" min="0.01" step="any" value={it.qty} aria-label="Quantity in one sale" onChange={(e) => set(i, { qty: e.target.value })} />
          {draft.length > 1 && <button className="ghost" aria-label="Remove this product" onClick={() => setDraft(draft.filter((_, k) => k !== i))}>×</button>}
        </div>
      ))}
      <div className="map-actions">
        <button className="link" onClick={() => setDraft([...draft, { itemSku: '', qty: '1' }])}><PlusIcon /> Add another product (combo)</button>
        <span className="spacer" />
        {onRemove && (
          <button className={armed ? 'danger' : 'ghost'} onClick={() => (armed ? onRemove() : setArmed(true))} disabled={busy} title="Its product cost will count as ₹0 until you map it again">
            {armed ? 'Click again to remove' : 'Remove mapping'}
          </button>
        )}
        <button onClick={onCancel} disabled={busy}>Cancel</button>
        <button className="primary" onClick={onSave} disabled={!valid || busy}>{busy ? 'Saving…' : 'Save'}</button>
      </div>
    </div>
  )
}

export default function SkuMapping() {
  const d = usePageData()
  const toast = useToast()
  const q = useQueryParam('q')
  const onlyUnmapped = useQueryParam('unmapped') === '1'
  const [saved, setSaved] = useState(null) // saved mappings: [{ channel, channelSku, itemSku, qty }]
  const [products, setProducts] = useState([])
  const [loadError, setLoadError] = useState('')
  const [editing, setEditing] = useState(null) // 'CHANNEL|SKU'
  const [draft, setDraft] = useState([])
  const [busy, setBusy] = useState(false)
  const file = useRef(null)

  const load = useCallback(async () => {
    try {
      const [m, c] = await Promise.all([getMappings(), getCosts()])
      setSaved(m)
      setProducts(latestPerItem(c))
      setLoadError('')
    } catch (e) {
      setLoadError(e.message)
    }
  }, [])
  useEffect(() => {
    load()
  }, [load])

  // one row per channel listing: everything sold this month, plus mappings saved for listings that did not sell this month
  const rows = useMemo(() => {
    if (!saved) return []
    const byKey = new Map()
    for (const m of saved) {
      const key = `${m.channel}|${m.channelSku}`
      const cur = byKey.get(key) || { key, channel: m.channel, channelSku: m.channelSku, title: '', items: [], netUnits: null, salesAmount: null, inReport: false }
      cur.items.push({ itemSku: m.itemSku, qty: Number(m.qty) })
      byKey.set(key, cur)
    }
    for (const l of d.full?.listings || []) {
      const key = `${l.channel}|${l.channelSku}`
      const cur = byKey.get(key) || { key, channel: l.channel, channelSku: l.channelSku, items: [] }
      Object.assign(cur, { title: l.title, netUnits: l.netUnits, salesAmount: l.salesAmount, inReport: true })
      byKey.set(key, cur)
    }
    return [...byKey.values()]
      .map((r) => ({ ...r, status: r.items.length ? 'Mapped' : 'Unmapped' }))
      .filter((r) => (d.channel === 'ALL' || r.channel === d.channel) && (!onlyUnmapped || r.status === 'Unmapped'))
  }, [saved, d.full, d.channel, onlyUnmapped])

  const startEdit = (r) => {
    setEditing(r.key)
    setDraft(r.items.length ? r.items.map((i) => ({ itemSku: i.itemSku, qty: String(i.qty) })) : [{ itemSku: '', qty: '1' }])
  }
  async function save(r) {
    setBusy(true)
    try {
      await setMapping({ channel: r.channel, channelSku: r.channelSku, items: draft.map((i) => ({ itemSku: i.itemSku, qty: Number(i.qty) })) })
      toast.ok(`Saved the mapping for ${r.channelSku}.`)
      setEditing(null)
      await load()
      refreshReports()
    } catch (e) {
      toast.error(e.message)
    } finally {
      setBusy(false)
    }
  }
  async function clear(r) {
    setBusy(true)
    try {
      await setMapping({ channel: r.channel, channelSku: r.channelSku, items: [] })
      toast.ok(`Removed the mapping for ${r.channelSku}.`)
      setEditing(null)
      await load()
      refreshReports()
    } catch (e) {
      toast.error(e.message)
    } finally {
      setBusy(false)
    }
  }
  async function importFile(e) {
    const f = e.target.files?.[0]
    e.target.value = ''
    if (!f) return
    try {
      const res = await importMappings(f)
      toast.ok(`Imported: ${res.channelSkusMapped} listings mapped${res.rowsSkippedWithoutItemSku ? `, ${res.rowsSkippedWithoutItemSku} rows skipped because they had no product SKU` : ''}.`)
      await load()
      refreshReports()
    } catch (err) {
      toast.error(err.message)
    }
  }
  async function template() {
    try {
      await downloadMappingTemplate(d.month, onlyUnmapped)
    } catch (e) {
      toast.error(e.message)
    }
  }

  const columns = [
    { key: 'channel', label: 'Channel', align: 'left', render: (r) => <Channel channel={r.channel} /> },
    { key: 'channelSku', label: 'Listing', align: 'left', render: (r) => <span className="two-line"><b>{r.channelSku}</b><small className="muted trunc">{r.title || (r.inReport ? '' : 'Did not sell this month')}</small></span> },
    {
      key: 'items', label: 'Mapped to', align: 'left', info: 'The product or products one sale of this listing uses up. A combo lists several, each with its quantity.',
      sortValue: (r) => r.items.map((i) => i.itemSku).join('+'),
      render: (r) => editing === r.key
        ? <Editor draft={draft} setDraft={setDraft} products={products} busy={busy} onSave={() => save(r)} onCancel={() => setEditing(null)} onRemove={r.items.length ? () => clear(r) : null} />
        : (
          <span className="map-cell">
            {r.items.length
              ? r.items.map((i, k) => <span key={i.itemSku}>{k > 0 && ' + '}<a href={`#${productLink('/app/catalogue/mapping', i.itemSku)}`}>{i.itemSku}</a> ×{i.qty}</span>)
              : <span className="muted">Not mapped</span>}
            <button className={r.items.length ? '' : 'primary'} onClick={() => startEdit(r)}>{r.items.length ? 'Edit' : 'Map'}</button>
          </span>
        ),
      csv: (r) => r.items.map((i) => `${i.itemSku} x${i.qty}`).join(' + '),
    },
    { key: 'netUnits', label: 'Net units', render: (r) => (r.netUnits == null ? '–' : num(r.netUnits)) },
    { key: 'salesAmount', label: 'Sales', render: (r) => (r.salesAmount == null ? '–' : money(r.salesAmount)) },
    {
      key: 'status', label: 'Status', align: 'left',
      // unmapped listings first, and among them the ones that sold the most
      sortValue: (r) => (r.status === 'Unmapped' ? 1e9 : 0) + (r.netUnits || 0),
      csv: (r) => r.status,
      render: (r) => <span className={`chip ${r.status === 'Unmapped' ? 'warn' : ''}`}>{r.status}</span>,
    },
  ]

  return (
    <PageGate data={d} needData={false}>
      {loadError && <Banner kind="error">Could not load the mappings: {loadError}</Banner>}
      {d.report && d.report.summary.listingsUnmapped > 0 && !onlyUnmapped && (
        <Banner kind="warn" action={<button onClick={() => setQuery({ unmapped: '1' })}>Show only unmapped</button>}>
          <b>{d.report.summary.listingsUnmapped} listings are not mapped</b> to one of your products, so their product cost counts as ₹0 and profit looks higher than it is.
        </Banner>
      )}
      <Section
        title="Channel listings"
        info="Each marketplace listing needs a product behind it, so Tamqor knows what it costs you."
        actions={
          <>
            <label className="check"><input type="checkbox" checked={onlyUnmapped} onChange={(e) => setQuery({ unmapped: e.target.checked ? '1' : null })} /> <span>Unmapped only</span></label>
            <button onClick={template}><DownloadIcon /> CSV template</button>
            <button onClick={() => file.current?.click()}><UploadIcon /> Import CSV</button>
            <input ref={file} type="file" accept=".csv,text/csv" hidden onChange={importFile} />
          </>
        }
      >
        {saved == null && !loadError ? (
          <p className="muted">Loading mappings…</p>
        ) : (
          <DataTable
            key={`${q}|${onlyUnmapped}`}
            columns={columns}
            rows={rows}
            rowKey={(r) => r.key}
            defaultSort={{ key: 'status', dir: 'desc' }}
            initialSearch={q}
            searchText={(r) => `${r.channel} ${r.channelSku} ${r.title} ${r.items.map((i) => i.itemSku).join(' ')}`}
            exportName={`sku-mapping-${d.month}`}
            empty={onlyUnmapped ? 'Every listing is mapped' : 'No listings yet'}
            emptyText={onlyUnmapped ? undefined : 'Upload a report and its listings appear here.'}
            maxHeight={640}
          />
        )}
      </Section>
    </PageGate>
  )
}
