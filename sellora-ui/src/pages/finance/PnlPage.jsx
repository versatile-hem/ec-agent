import { useMemo, useState } from 'react'
import { copyExpenses, downloadExcel } from '../../api'
import { Waterfall } from '../../charts/charts'
import { IncompleteBanner } from '../../components/Banners'
import { Channel } from '../../components/Badges'
import DataTable from '../../components/DataTable'
import { DownloadIcon } from '../../components/Icons'
import MapDialog, { UnmappedPill } from '../../components/MapDialog'
import PageGate from '../../components/PageGate'
import { useToast } from '../../components/toastContext'
import { Banner, Section } from '../../components/ui'
import { money, money2, monthLabel, num, pct } from '../../format'
import { productLink } from '../../lib/links'
import { adsAboveContribution, listingFees, netMargin, parseMappedTo, payoutAfterAds, pnlLines } from '../../lib/metrics'
import { link, useQueryParam } from '../../site/route'
import { refreshReports } from '../../state/reports'
import { usePageData } from '../../state/usePageData'

const NAMES = { FLIPKART: 'Flipkart', MEESHO: 'Meesho' }

export default function PnlPage() {
  const d = usePageData()
  const toast = useToast()
  const q = useQueryParam('q')
  const [mapping, setMapping] = useState(null)
  const [busy, setBusy] = useState(false)
  const r = d.report
  const s = r?.summary

  const columns = useMemo(() => {
    if (!r || !d.full) return []
    const by = d.full.byChannel || {}
    const all = { key: 'ALL', label: 'All channels', summary: d.full.summary, listings: d.full.listings }
    const one = (c) => ({ key: c, label: NAMES[c] || c, summary: by[c], listings: (d.full.listings || []).filter((l) => l.channel === c) })
    return d.channel === 'ALL' ? [all, ...Object.keys(by).map(one)] : [one(d.channel)]
  }, [r, d.full, d.channel])

  const lines = useMemo(() => (r ? pnlLines(r.summary, r.listings) : []), [r])
  const tableLines = useMemo(() => columns.map((c) => pnlLines(c.summary, c.listings)), [columns])

  const noExpenses = s && !(s.fixedExpensesTotal > 0) && !(s.perUnitExpenseRate > 0)

  async function copyFromLast() {
    setBusy(true)
    try {
      const rows = await copyExpenses(d.prevMonth, d.month)
      refreshReports()
      toast.ok(`Copied ${rows.length} expenses from ${monthLabel(d.prevMonth)}.`)
    } catch (e) {
      toast.error(e.message)
    } finally {
      setBusy(false)
    }
  }
  async function excel() {
    try {
      await downloadExcel(d.month)
    } catch (e) {
      toast.error(e.message)
    }
  }

  const cols = [
    { key: 'channel', label: 'Channel', align: 'left', render: (l) => <Channel channel={l.channel} /> },
    {
      key: 'channelSku', label: 'Listing', align: 'left', info: 'The marketplace\'s own code for this listing.',
      render: (l) => (<span className="two-line"><b>{l.channelSku}</b><small className="muted trunc">{l.title}</small></span>),
    },
    {
      key: 'mappedTo', label: 'Mapped to', align: 'left', info: 'Which of your products this listing sells. Unmapped listings have no product cost, so their profit is too high.',
      render: (l) => l.mappingSource === 'UNMAPPED'
        ? <UnmappedPill onClick={() => setMapping(l)} />
        : parseMappedTo(l.mappedTo).map((p, i) => (<span key={p.sku}>{i > 0 && ' + '}<a href={`#${productLink('/app/finance/pnl', p.sku)}`}>{p.sku}</a> ×{p.qty}</span>)),
      sortValue: (l) => l.mappedTo || '',
    },
    { key: 'netUnits', label: 'Net units', render: (l) => num(l.netUnits) },
    { key: 'salesAmount', label: 'Sales', render: (l) => money(l.salesAmount) },
    { key: 'fees', label: 'Fees & deductions', info: 'What the marketplace charged: commission, shipping, returns and similar.', render: (l) => money(listingFees(l)), sortValue: (l) => listingFees(l) },
    { key: 'ads', label: 'Ads', render: (l) => money(l.ads) },
    { key: 'payout', label: 'Final settlement payout', info: 'What the marketplace pays you after its fees and the ads it took from the payout, before tax credits.', render: (l) => money(payoutAfterAds(l.salesAmount, listingFees(l), l.ads)), sortValue: (l) => payoutAfterAds(l.salesAmount, listingFees(l), l.ads) },
    { key: 'outputGst', label: 'Output GST', render: (l) => money(l.outputGst) },
    { key: 'productCost', label: 'Product cost', render: (l) => money(l.productCost) },
    { key: 'profit', label: 'Profit', render: (l) => <b>{money(l.profit)}</b>, sortValue: (l) => l.profit, csv: (l) => l.profit },
    { key: 'marginPercent', label: 'Margin', render: (l) => (l.marginPercent == null ? '–' : pct(l.marginPercent)), tone: (l) => (l.marginPercent < 0 ? 'neg' : '') },
    {
      key: 'issues', label: 'Issues', align: 'left', info: 'Things that make this row\'s profit unreliable, or a reason to act on it.',
      render: (l) => {
        const list = [...(l.issues || []).filter((i) => !/^Not mapped/.test(i)), ...(adsAboveContribution(l) ? ['Ads cost more than it earns'] : [])]
        return list.length ? <span className="chips">{list.map((i) => <span key={i} className="chip warn" title={i}>{i.length > 38 ? `${i.slice(0, 36)}…` : i}</span>)}</span> : ''
      },
      sortValue: (l) => (l.issues || []).length + (adsAboveContribution(l) ? 1 : 0), csv: (l) => (l.issues || []).join('; '),
    },
  ]

  return (
    <PageGate data={d}>
      {r && s && (
        <>
          <IncompleteBanner report={r} />
          {noExpenses && (
            <Banner kind="warn" action={<button disabled={busy} onClick={copyFromLast}>Copy from {monthLabel(d.prevMonth)}</button>}>
              <b>No expenses entered for {monthLabel(d.month)}.</b> Profit does not include rent, salaries or packing until you add them. <a href={`#${link('/app/finance/expenses')}`}>Add expenses</a>.
            </Banner>
          )}

          <Section
            title="From sales to profit"
            info="Start with what customers paid, then take off each cost in turn. What is left at the end is your profit."
            actions={<button onClick={excel}><DownloadIcon /> Excel</button>}
          >
            <div className="card"><Waterfall lines={lines} /></div>
          </Section>

          <Section title="By channel" info="The same lines for each marketplace, so you can see where the money is made.">
            <div className="table-wrap card flush">
              <table>
                <thead>
                  <tr><th className="left">Line</th>{columns.map((c) => <th key={c.key}>{c.label}</th>)}</tr>
                </thead>
                <tbody>
                  {(tableLines[0] || []).map((line, i) => (
                    <tr key={line.key} className={line.kind === 'total' ? 'total-row' : ''}>
                      <td className="left">{line.label}</td>
                      {tableLines.map((col, j) => <td key={columns[j].key} className={col[i].value < 0 ? 'neg' : ''}>{money(col[i].value)}</td>)}
                    </tr>
                  ))}
                  <tr><td className="left muted">Net units</td>{columns.map((c) => <td key={c.key}>{num(c.summary?.netUnits)}</td>)}</tr>
                  <tr><td className="left muted">Net margin</td>{columns.map((c) => <td key={c.key}>{pct(netMargin(c.summary))}</td>)}</tr>
                  <tr><td className="left muted">Profit per unit</td>{columns.map((c) => <td key={c.key}>{c.summary?.netUnits > 0 ? money2(c.summary.profit / c.summary.netUnits) : '–'}</td>)}</tr>
                </tbody>
              </table>
            </div>
            {Object.keys(s.expenseBreakup || {}).length > 0 && (
              <p className="muted small">
                Expenses included: {Object.entries(s.expenseBreakup).map(([k, v]) => `${k.replace('FIXED_MONTHLY - ', '').replace('PER_UNIT - ', '')} ${money(v)}`).join(' · ')}. <a href={`#${link('/app/finance/expenses')}`}>Edit</a>
              </p>
            )}
          </Section>

          <Section title="Listings, worst first" info="Every marketplace listing sold this month. The ones losing the most money are at the top.">
            <DataTable
              key={q}
              columns={cols}
              rows={r.listings || []}
              rowKey={(l) => `${l.channel}|${l.channelSku}`}
              defaultSort={{ key: 'profit', dir: 'asc' }}
              initialSearch={q}
              searchText={(l) => `${l.channel} ${l.channelSku} ${l.title} ${l.mappedTo}`}
              exportName={`pnl-listings-${d.month}`}
              empty="No listings this month"
              maxHeight={620}
              totals={(rows) => ({ channelSku: 'Total', netUnits: num(rows.reduce((t, l) => t + (l.netUnits || 0), 0)), salesAmount: money(rows.reduce((t, l) => t + (l.salesAmount || 0), 0)), settlement: money(rows.reduce((t, l) => t + (l.settlement || 0), 0)), ads: money(rows.reduce((t, l) => t + (l.ads || 0), 0)), outputGst: money(rows.reduce((t, l) => t + (l.outputGst || 0), 0)), productCost: money(rows.reduce((t, l) => t + (l.productCost || 0), 0)), profit: money(rows.reduce((t, l) => t + (l.profit || 0), 0)) })}
            />
          </Section>
          {mapping && <MapDialog listing={mapping} onClose={() => setMapping(null)} onSaved={refreshReports} />}
        </>
      )}
    </PageGate>
  )
}
