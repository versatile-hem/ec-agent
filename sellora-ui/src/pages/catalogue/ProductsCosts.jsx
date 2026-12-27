// Catalogue > Products & costs: what each of your products costs you, with its price history.
import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { deleteProduct, getCosts, importCosts } from '../../api'
import DataTable from '../../components/DataTable'
import Drawer from '../../components/Drawer'
import { DownloadIcon, PlusIcon, UploadIcon } from '../../components/Icons'
import PageGate from '../../components/PageGate'
import ProductForm from '../../components/ProductForm'
import { useToast } from '../../components/toastContext'
import { Banner, Section } from '../../components/ui'
import { money2, num } from '../../format'
import { productLink } from '../../lib/links'
import { latestPerItem } from '../../lib/products'
import { productsMissingCost } from '../../lib/metrics'
import { setQuery, useQueryParam } from '../../site/route'
import { refreshReports } from '../../state/reports'
import { usePageData } from '../../state/usePageData'

export default function ProductsCosts() {
  const d = usePageData()
  const toast = useToast()
  const q = useQueryParam('q')
  const [costs, setCosts] = useState(null)
  const [error, setError] = useState('')
  const [form, setForm] = useState(null) // null = closed, {} = add, { product } = edit
  const [history, setHistory] = useState(null) // item sku
  const [busy, setBusy] = useState(false)
  const file = useRef(null)

  const load = useCallback(async () => {
    try {
      setCosts(await getCosts())
      setError('')
    } catch (e) {
      setError(e.message)
    }
  }, [])
  useEffect(() => {
    load()
  }, [load])

  const sold = useMemo(() => new Map((d.full?.products || []).map((p) => [p.itemSku, p])), [d.full])
  const rows = useMemo(
    () => latestPerItem(costs || []).map((c) => ({ ...c, unitsSold: sold.get(c.itemSku)?.unitsSold ?? null, profitPerUnit: sold.get(c.itemSku)?.profitPerUnit ?? null })),
    [costs, sold],
  )
  const missing = useMemo(() => productsMissingCost(d.full).filter((sku) => !rows.some((r) => r.itemSku === sku)), [d.full, rows])
  const saved = () => { load(); refreshReports() }

  /** Asks first, then deletes. If listings still use the product the server says so and we ask once more. */
  async function onDelete(c) {
    const name = c.itemName && c.itemName !== c.itemSku ? `${c.itemSku} (${c.itemName})` : c.itemSku
    if (!window.confirm(`Delete ${name}?\n\nIts cost history is removed, so past months will count this product at ₹0 cost. This cannot be undone.`)) return
    setBusy(true)
    try {
      try {
        await deleteProduct(c.itemSku, false)
      } catch (err) {
        if (err.status !== 409) throw err
        if (!window.confirm(`${err.message}\n\nDelete it anyway?`)) return
        await deleteProduct(c.itemSku, true)
      }
      toast.ok(`Deleted ${c.itemSku}.`)
      saved()
    } catch (err) {
      toast.error(err.message)
    } finally {
      setBusy(false)
    }
  }

  async function onImport(e) {
    const f = e.target.files?.[0]
    e.target.value = ''
    if (!f) return
    setBusy(true)
    try {
      const res = await importCosts(f)
      toast.ok(`Imported ${res.costsSaved} costs${res.rowsSkipped ? `, skipped ${res.rowsSkipped} rows` : ''}.`)
      saved()
    } catch (err) {
      toast.error(err.message)
    } finally {
      setBusy(false)
    }
  }

  /** A CSV in the shape the import reads, with the products already in it, so a price can be changed in a spreadsheet. */
  function downloadTemplate() {
    const cell = (v) => (v == null ? '' : /[",\n]/.test(String(v)) ? `"${String(v).replace(/"/g, '""')}"` : String(v))
    const head = ['item_sku', 'item_name', 'purchase_price', 'purchase_gst', 'packing_cost', 'sale_gst_rate', 'effective_from']
    const lines = rows.length
      ? rows.map((c) => [c.itemSku, c.itemName, c.purchasePrice ?? c.costPrice, c.purchaseGst ?? 0, c.packingCost ?? 0, c.saleGstRate, ''].map(cell).join(','))
      : ['EK_EXAMPLE,Example product,129,0,11,18,']
    const blob = new Blob(['\ufeff' + [head.join(','), ...lines].join('\r\n')], { type: 'text/csv;charset=utf-8' })
    const url = URL.createObjectURL(blob)
    const a = document.createElement('a')
    a.href = url
    a.download = 'products-and-costs-template.csv'
    a.click()
    URL.revokeObjectURL(url)
  }

  const cols = [
    { key: 'itemSku', label: 'Product', align: 'left', render: (c) => <span className="two-line"><a href={`#${productLink('/app/catalogue/products', c.itemSku)}`}>{c.itemSku}</a>{c.itemName && c.itemName !== c.itemSku && <small className="muted trunc">{c.itemName}</small>}</span> },
    { key: 'purchasePrice', label: 'Buying price', info: 'What you pay for one unit (one pack), before GST. Blank for products saved before the parts were kept: edit them to split the cost.', render: (c) => (c.purchasePrice == null ? <span className="muted">–</span> : money2(c.purchasePrice)), sortValue: (c) => c.purchasePrice, csv: (c) => c.purchasePrice ?? '' },
    { key: 'purchaseGst', label: 'GST not claimed', info: 'Purchase GST you cannot claim back, per unit. Zero when you claim all of it, which is the usual case.', render: (c) => (c.purchaseGst == null ? <span className="muted">–</span> : money2(c.purchaseGst)), sortValue: (c) => c.purchaseGst, csv: (c) => c.purchaseGst ?? '' },
    { key: 'packingCost', label: 'Packing', info: 'Packing material for one unit.', render: (c) => (c.packingCost == null ? <span className="muted">–</span> : money2(c.packingCost)), sortValue: (c) => c.packingCost, csv: (c) => c.packingCost ?? '' },
    { key: 'costPrice', label: 'Cost per unit', info: 'Buying price + GST not claimed + packing. This is the cost that goes into your profit.', render: (c) => <b>{money2(c.costPrice)}</b> },
    { key: 'saleGstRate', label: 'Sale GST', info: 'The GST rate you charge customers on this product.', render: (c) => (c.saleGstRate == null ? '–' : `${Number(c.saleGstRate)}%`) },
    { key: 'effectiveFrom', label: 'Cost since', align: 'left', info: 'The date this cost starts to count. Older months keep the older cost.', render: (c) => String(c.effectiveFrom) },
    { key: 'unitsSold', label: `Sold in ${d.month}`, render: (c) => (c.unitsSold == null ? '–' : num(c.unitsSold)) },
    { key: 'profitPerUnit', label: 'Profit / unit', render: (c) => (c.profitPerUnit == null ? '–' : money2(c.profitPerUnit)) },
    {
      key: 'actions', label: '', align: 'left', render: (c) => (
        <span className="row-actions">
          <button onClick={(e) => { e.stopPropagation(); setForm({ product: c }) }}>Edit</button>
          <button className="ghost" onClick={(e) => { e.stopPropagation(); setHistory(c.itemSku) }}>History</button>
          <button className="danger" disabled={busy} onClick={(e) => { e.stopPropagation(); onDelete(c) }}>Delete</button>
        </span>
      ), sortValue: () => 0, csv: () => '',
    },
  ]

  const historyRows = history ? (costs || []).filter((c) => c.itemSku === history).sort((a, b) => String(b.effectiveFrom).localeCompare(String(a.effectiveFrom))) : []

  return (
    <PageGate data={d} needData={false}>
      {error && <div className="alert error" role="alert">Could not load the costs: {error}</div>}
      {missing.length > 0 && (
        <Banner kind="warn">
          <b>{missing.length} products sold this month have no cost price:</b> {missing.slice(0, 6).join(', ')}{missing.length > 6 ? '…' : ''}. Until you add one, their product cost counts as ₹0 and profit looks higher than it is.
        </Banner>
      )}
      <Section
        title="Your products"
        info="Each of your own products and what one unit costs you. Marketplace listings are linked to these on the SKU mapping page."
        actions={
          <>
            <input ref={file} type="file" accept=".csv,text/csv" hidden onChange={onImport} />
            <button onClick={downloadTemplate} title="A CSV with your products and the columns the import reads"><DownloadIcon /> CSV template</button>
            <button disabled={busy} onClick={() => file.current?.click()} title="Columns: item_sku, item_name, purchase_price, purchase_gst, packing_cost, sale_gst_rate, effective_from"><UploadIcon /> Import CSV</button>
            <button className="primary" onClick={() => setForm({})}><PlusIcon /> Add product</button>
          </>
        }
      >
        {!costs && !error ? <p className="muted">Loading…</p> : (
          <DataTable
            key={q}
            columns={cols}
            rows={rows}
            rowKey={(c) => c.itemSku}
            defaultSort={{ key: 'itemSku', dir: 'asc' }}
            initialSearch={q}
            searchText={(c) => `${c.itemSku} ${c.itemName}`}
            onRowClick={(c) => setQuery({ product: c.itemSku })}
            exportName="products-and-costs"
            empty="No products yet"
            emptyText="Add your first product, or import a CSV, to start counting product costs."
            maxHeight={640}
          />
        )}
        <p className="muted small">
          {rows.length} products. The cost per unit is the buying price before GST (the GST you claim back is not a cost) plus packing. For a book bought at ₹129 with ₹11 of packing, the cost is ₹140.
        </p>
      </Section>

      {form && <ProductForm product={form.product} onClose={() => setForm(null)} onSaved={saved} />}
      {history && (
        <Drawer title={history} subtitle="Cost history, newest first" onClose={() => setHistory(null)}>
          <div className="card flush">
            <table>
              <thead><tr><th className="left">Cost since</th><th>Cost / unit</th><th>Sale GST</th></tr></thead>
              <tbody>
                {historyRows.map((c) => (
                  <tr key={`${c.itemSku}|${c.effectiveFrom}`}><td className="left">{String(c.effectiveFrom)}</td><td>{money2(c.costPrice)}</td><td>{c.saleGstRate == null ? '–' : `${Number(c.saleGstRate)}%`}</td></tr>
                ))}
              </tbody>
            </table>
          </div>
          <p className="muted small">A new cost only applies from its date. Reports for earlier months keep using the cost that was in force then.</p>
        </Drawer>
      )}
    </PageGate>
  )
}
