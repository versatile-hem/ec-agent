import { useMemo } from 'react'
import { money, money2, monthLabel, num, pct } from '../format'
import { itemLink } from '../lib/links'
import { adsPctOfSales, parseMappedTo } from '../lib/metrics'
import { usePageData } from '../state/usePageData'
import { link, setQuery } from '../site/route'
import { Channel } from './Badges'
import DataTable from './DataTable'
import Drawer from './Drawer'
import { LockIcon } from './Icons'
import { Kpi } from './ui'

const n = (v) => (typeof v === 'number' && Number.isFinite(v) ? v : 0)

/** Product 360: everything about one product in the selected month, across channels. Opens from search or any product link (?product=SKU). */
export default function ProductDrawer({ sku }) {
  const data = usePageData()
  const report = data.full
  const close = () => setQuery({ product: null })

  const view = useMemo(() => {
    if (!report) return null
    const row = (report.products || []).find((p) => p.itemSku === sku)
    // a listing's numbers are shared between its products by quantity (a single-product listing gives it all)
    const parts = []
    for (const l of report.listings || []) {
      const items = parseMappedTo(l.mappedTo)
      const mine = items.find((i) => i.sku === sku)
      if (!mine) continue
      const weight = items.reduce((t, i) => t + i.qty, 0) || 1
      parts.push({ l, share: mine.qty / weight, combo: items.length > 1 })
    }
    const byChannel = {}
    for (const { l, share } of parts) {
      const c = (byChannel[l.channel] ||= { channel: l.channel, units: 0, revenue: 0, ads: 0, profit: 0, dispatched: 0, rto: 0, returns: 0, sales: 0 })
      c.units += n(l.netUnits) * share
      c.revenue += (n(l.salesAmount) - n(l.outputGst)) * share
      c.sales += n(l.salesAmount) * share
      c.ads += n(l.ads) * share
      c.profit += n(l.profit) * share
      c.dispatched += n(l.dispatchedUnits) * share
      c.rto += n(l.rtoUnits) * share
      c.returns += n(l.customerReturnUnits) * share
    }
    const total = Object.values(byChannel).reduce(
      (t, c) => ({ units: t.units + c.units, revenue: t.revenue + c.revenue, ads: t.ads + c.ads, profit: t.profit + c.profit, dispatched: t.dispatched + c.dispatched, rto: t.rto + c.rto, returns: t.returns + c.returns, sales: t.sales + c.sales }),
      { units: 0, revenue: 0, ads: 0, profit: 0, dispatched: 0, rto: 0, returns: 0, sales: 0 },
    )
    return { row, parts, channels: Object.values(byChannel), total }
  }, [report, sku])

  const listingCols = [
    { key: 'channel', label: 'Channel', align: 'left', render: (r) => <Channel channel={r.l.channel} />, sortValue: (r) => r.l.channel },
    { key: 'sku', label: 'Listing', align: 'left', render: (r) => <a href={`#${itemLink({ channelSku: r.l.channelSku, kinds: [] })}`} onClick={close}>{r.l.channelSku}</a>, sortValue: (r) => r.l.channelSku },
    { key: 'netUnits', label: 'Net units', render: (r) => num(r.l.netUnits), sortValue: (r) => r.l.netUnits },
    { key: 'ads', label: 'Ads', render: (r) => money(r.l.ads), sortValue: (r) => r.l.ads },
    { key: 'profit', label: 'Profit', render: (r) => money(r.l.profit), sortValue: (r) => r.l.profit },
    { key: 'combo', label: 'Shared', align: 'left', render: (r) => (r.combo ? 'Combo, split by quantity' : ''), sortValue: (r) => (r.combo ? 1 : 0) },
  ]

  return (
    <Drawer title={view?.row?.itemName || sku} subtitle={`${sku} · ${monthLabel(data.month)}`} onClose={close} wide>
      {data.loading && !report ? (
        <p className="muted">Loading…</p>
      ) : !view || (view.parts.length === 0 && !view.row) ? (
        <div className="alert warn">
          No sales of {sku} in {monthLabel(data.month)}. If it should have sold, check{' '}
          <a href={`#${link('/app/catalogue/mapping')}`} onClick={close}>SKU mapping</a>.
        </div>
      ) : (
        <>
          <div className="kpis">
            <Kpi label="Units sold" value={num(view.row?.unitsSold ?? Math.round(view.total.units))} info="Items you really sold: sent out, minus the ones that came back." />
            <Kpi label="Net revenue" value={money(view.total.revenue)} info="What customers paid, without the GST inside the price." />
            <Kpi label="Profit" value={money(view.row?.profit ?? view.total.profit)} tone={(view.row?.profit ?? view.total.profit) < 0 ? 'neg' : 'pos'} info="What is left after marketplace fees, GST, ads, product cost and expenses." />
            <Kpi label="Profit per unit" value={view.row?.profitPerUnit != null ? money2(view.row.profitPerUnit) : '–'} info="Profit divided by the units sold." />
          </div>

          <h3>By channel</h3>
          <DataTable
            search={false}
            rowKey={(r) => r.channel}
            columns={[
              { key: 'channel', label: 'Channel', align: 'left', render: (r) => <Channel channel={r.channel} /> },
              { key: 'units', label: 'Units', render: (r) => num(Math.round(r.units)) },
              { key: 'revenue', label: 'Net revenue', render: (r) => money(r.revenue) },
              { key: 'ads', label: 'Ads', render: (r) => money(r.ads) },
              { key: 'profit', label: 'Profit', render: (r) => money(r.profit) },
            ]}
            rows={view.channels}
            empty="No channel sales"
          />

          <h3>Ads and returns</h3>
          <div className="kpis">
            <Kpi label="Ads" value={money(view.total.ads)} sub={view.total.sales ? `${pct(adsPctOfSales({ ads: view.total.ads, salesAmount: view.total.sales }))} of sales` : undefined} info="What you spent on marketplace ads for this product, without the GST on the ads." />
            <Kpi label="Return rate" value={view.total.dispatched ? pct(((view.total.rto + view.total.returns) / view.total.dispatched) * 100) : '–'} sub={`${num(Math.round(view.total.rto))} RTO · ${num(Math.round(view.total.returns))} customer returns`} info="Items that came back as a share of items sent out." />
          </div>

          <h3>Its listings</h3>
          <DataTable columns={listingCols} rows={view.parts} rowKey={(r) => `${r.l.channel}|${r.l.channelSku}`} search={false} empty="No listings sold this month" />

          <div className="locked-note">
            <LockIcon /> <span>Stock, reorder and purchases arrive with Inventory. Not set up yet.</span>
          </div>
          <p>
            <a className="btn" href={`#${link('/app/catalogue/products', { q: sku })}`} onClick={close}>
              See cost and history
            </a>
          </p>
        </>
      )}
    </Drawer>
  )
}
