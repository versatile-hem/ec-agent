// Sales: the overview, the two channels side by side, and every product.
import { useMemo } from 'react'
import { HBars, SplitBar } from '../../charts/charts'
import { IncompleteBanner } from '../../components/Banners'
import { Channel } from '../../components/Badges'
import DataTable from '../../components/DataTable'
import PageGate from '../../components/PageGate'
import { Kpi, Section } from '../../components/ui'
import { money, money2, num, pct } from '../../format'
import { productLink } from '../../lib/links'
import { avgSellingPrice, change, feesAmount, netMargin, netRevenue, payoutAfterAds, productRevenue, returnRate, taxCreditsTotal } from '../../lib/metrics'
import { link, setQuery } from '../../site/route'
import { usePageData } from '../../state/usePageData'

/** The channels to show: all of them, or only the one picked in the top bar. */
function channelRows(d) {
  return Object.entries(d.full?.byChannel || {})
    .filter(([c]) => d.channel === 'ALL' || c === d.channel)
    .map(([channel, s]) => ({ channel, ...s }))
}

export function SalesOverview() {
  const d = usePageData()
  const r = d.report
  const s = r?.summary
  const p = d.prev?.summary

  const split = useMemo(
    () => channelRows(d).map((c) => ({ label: c.channel === 'FLIPKART' ? 'Flipkart' : c.channel === 'MEESHO' ? 'Meesho' : c.channel, value: netRevenue(c) })),
    [d],
  )
  const topProducts = useMemo(() => {
    if (!r) return []
    const names = new Map((r.products || []).map((x) => [x.itemSku, x.itemName]))
    return [...productRevenue(r.listings)]
      .map(([sku, v]) => ({ sku, name: names.get(sku), ...v }))
      .sort((a, b) => b.revenue - a.revenue)
      .slice(0, 8)
  }, [r])

  return (
    <PageGate data={d}>
      {r && s && (
        <>
          <IncompleteBanner report={r} />
          <div className="kpis">
            <Kpi label="Net revenue" info="What customers paid, without the GST inside the price." value={money(netRevenue(s))} change={p ? change(netRevenue(s), netRevenue(p)) : null} />
            <Kpi label="Units sold" info="Items you sent out, minus the ones that came back." value={num(s.netUnits)} change={p ? change(s.netUnits, p.netUnits) : null} />
            <Kpi label="Average selling price" info="Sales divided by the units sold. GST is inside the price." value={money2(avgSellingPrice(s))} change={p ? change(avgSellingPrice(s), avgSellingPrice(p)) : null} />
            <Kpi label="Return rate" info="Share of the items you sent out that came back." value={pct(returnRate(s))} change={p ? change(returnRate(s), returnRate(p), { mode: 'pts', goodWhen: 'down' }) : null} to={link('/app/operations/returns')} />
            <Kpi label="Net margin" info="Profit as a share of net revenue." value={pct(netMargin(s))} change={p ? change(netMargin(s), netMargin(p), { mode: 'pts' }) : null} to={link('/app/finance/pnl')} />
          </div>

          <div className="two-col">
            <Section title="Revenue by channel" info="Net revenue, split between the marketplaces.">
              <div className="card"><SplitBar parts={split} /></div>
            </Section>
            <Section title="Biggest products by revenue" info="Net revenue of each of your products. A combo listing is shared between its products.">
              <div className="card">
                <HBars
                  empty="No product is mapped yet, so revenue cannot be split by product."
                  rows={topProducts.map((x) => ({ key: x.sku, label: x.sku, sub: `${num(x.units)} units`, value: x.revenue, href: productLink('/app/sales/overview', x.sku) }))}
                />
              </div>
            </Section>
          </div>
          <p className="muted small">
            See <a href={`#${link('/app/sales/channel')}`}>every channel</a> or <a href={`#${link('/app/sales/product')}`}>every product</a>.
          </p>
        </>
      )}
    </PageGate>
  )
}

export function SalesByChannel() {
  const d = usePageData()
  const rows = channelRows(d)
  const credits = (channel) => taxCreditsTotal((d.full?.listings || []).filter((l) => l.channel === channel))
  const fees = (c) => feesAmount(c, credits(c.channel))

  const cols = [
    { key: 'channel', label: 'Channel', align: 'left', render: (c) => <Channel channel={c.channel} /> },
    { key: 'dispatchedUnits', label: 'Sent out', render: (c) => num(c.dispatchedUnits) },
    { key: 'returnedUnits', label: 'Came back', render: (c) => num(c.returnedUnits) },
    { key: 'netUnits', label: 'Net units', render: (c) => num(c.netUnits) },
    { key: 'salesAmount', label: 'Sales', render: (c) => money(c.salesAmount) },
    { key: 'netRevenue', label: 'Net revenue', info: 'Sales without the GST inside the price.', render: (c) => money(netRevenue(c)), sortValue: (c) => netRevenue(c) },
    { key: 'fees', label: 'Fees & deductions', info: 'What the marketplace charged: commission, shipping, returns and similar.', render: (c) => money(fees(c)), sortValue: (c) => fees(c) },
    { key: 'ads', label: 'Ads', render: (c) => money(c.ads) },
    { key: 'payout', label: 'Final settlement payout', info: 'What the marketplace pays you after its fees and the ads it took from the payout, before tax credits.', render: (c) => money(payoutAfterAds(c.salesAmount, fees(c), c.ads)), sortValue: (c) => payoutAfterAds(c.salesAmount, fees(c), c.ads) },
    { key: 'profit', label: 'Profit', render: (c) => <b>{money(c.profit)}</b> },
    { key: 'margin', label: 'Margin', render: (c) => pct(netMargin(c)), sortValue: (c) => netMargin(c) },
    { key: 'asp', label: 'Avg price', render: (c) => money2(avgSellingPrice(c)), sortValue: (c) => avgSellingPrice(c) },
    { key: 'rr', label: 'Return rate', render: (c) => pct(returnRate(c)), sortValue: (c) => returnRate(c) },
  ]

  return (
    <PageGate data={d}>
      <Section title="Channels side by side" info="The same figures for each marketplace for the month chosen above.">
        <DataTable columns={cols} rows={rows} rowKey={(c) => c.channel} search={false} exportName={`sales-by-channel-${d.month}`} empty="No channel has data this month" />
      </Section>
    </PageGate>
  )
}

export function SalesByProduct() {
  const d = usePageData()
  const r = d.report

  const cols = [
    { key: 'itemSku', label: 'Product', align: 'left', render: (p) => <span className="two-line"><b>{p.itemSku}</b>{p.itemName && p.itemName !== p.itemSku && <small className="muted trunc">{p.itemName}</small>}</span> },
    { key: 'unitsSold', label: 'Units sold', render: (p) => num(p.unitsSold) },
    { key: 'costPrice', label: 'Cost / unit', render: (p) => (p.costPrice == null ? <span className="chip warn">No cost</span> : money2(p.costPrice)), sortValue: (p) => p.costPrice },
    { key: 'settlement', label: 'Settlement before ads', info: 'What the marketplace pays you after its fees, before ads and tax credits. Ads are taken off on their own line, so they are counted once.', render: (p) => money(p.settlement) },
    { key: 'ads', label: 'Ads', render: (p) => money(p.ads) },
    { key: 'outputGst', label: 'Output GST', render: (p) => money(p.outputGst) },
    { key: 'productCost', label: 'Product cost', render: (p) => money(p.productCost) },
    { key: 'profit', label: 'Profit', render: (p) => <b>{money(p.profit)}</b> },
    { key: 'profitPerUnit', label: 'Profit / unit', render: (p) => money2(p.profitPerUnit) },
  ]

  return (
    <PageGate data={d}>
      {r && (
        <>
          <IncompleteBanner report={r} />
          <Section title="Every product" info="Each of your own products, with everything its listings sold. Click one for the full picture.">
            <DataTable
              columns={cols}
              rows={r.products || []}
              rowKey={(p) => p.itemSku}
              defaultSort={{ key: 'profit', dir: 'desc' }}
              searchText={(p) => `${p.itemSku} ${p.itemName}`}
              onRowClick={(p) => setQuery({ product: p.itemSku })}
              exportName={`sales-by-product-${d.month}`}
              empty="No product is mapped yet"
              emptyText="Map your marketplace listings to your products and they appear here."
              maxHeight={640}
            />
          </Section>
        </>
      )}
    </PageGate>
  )
}
