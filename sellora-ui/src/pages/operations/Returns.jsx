// Operations: what comes back, and from which listings.
import { useMemo, useState } from 'react'
import { SplitBar } from '../../charts/charts'
import { Channel } from '../../components/Badges'
import DataTable from '../../components/DataTable'
import PageGate from '../../components/PageGate'
import { Kpi, Section } from '../../components/ui'
import { money, num, pct } from '../../format'
import { change, customerReturnRate, returnRate, rtoRate } from '../../lib/metrics'
import { useQueryParam } from '../../site/route'
import { usePageData } from '../../state/usePageData'

const share = (a, b) => (b > 0 ? (a / b) * 100 : null)

export default function Returns() {
  const d = usePageData()
  const q = useQueryParam('q')
  const r = d.report
  const s = r?.summary
  const p = d.prev
  const [minUnits, setMinUnits] = useState(5)

  const rows = useMemo(
    () => (r?.listings || [])
      .filter((l) => l.dispatchedUnits >= minUnits)
      .map((l) => ({
        ...l,
        returned: (l.rtoUnits || 0) + (l.customerReturnUnits || 0),
        rate: share((l.rtoUnits || 0) + (l.customerReturnUnits || 0), l.dispatchedUnits),
      })),
    [r, minUnits],
  )

  const cols = [
    { key: 'channel', label: 'Channel', align: 'left', render: (l) => <Channel channel={l.channel} /> },
    { key: 'channelSku', label: 'Listing', align: 'left', render: (l) => <span className="two-line"><b>{l.channelSku}</b><small className="muted trunc">{l.title}</small></span> },
    { key: 'dispatchedUnits', label: 'Sent out', render: (l) => num(l.dispatchedUnits) },
    { key: 'rtoUnits', label: 'RTO', info: 'Return to origin: the courier could not deliver and the parcel came back to you.', render: (l) => num(l.rtoUnits) },
    { key: 'customerReturnUnits', label: 'Customer returns', info: 'The customer received it and sent it back.', render: (l) => num(l.customerReturnUnits) },
    { key: 'cancelledUnits', label: 'Cancelled', render: (l) => num(l.cancelledUnits) },
    { key: 'rate', label: 'Return rate', info: 'RTO plus customer returns, as a share of what you sent out.', render: (l) => (l.rate == null ? '–' : <b className={l.rate >= 15 ? 'neg' : ''}>{pct(l.rate)}</b>), sortValue: (l) => l.rate },
    { key: 'returnLoss', label: 'Return loss', info: 'Money lost on the items that came back: shipping and fees you still paid, and stock you cannot resell.', render: (l) => money(l.returnLoss) },
  ]

  return (
    <PageGate data={d}>
      {r && s && (
        <>
          <div className="kpis">
            <Kpi label="Return rate" info="Share of the items you sent out that came back, for any reason." value={pct(returnRate(s))} change={p ? change(returnRate(s), returnRate(p.summary), { mode: 'pts', goodWhen: 'down' }) : null} />
            <Kpi label="RTO rate" info="Share that came back because the courier could not deliver." value={pct(rtoRate(r.listings))} change={p ? change(rtoRate(r.listings), rtoRate(p.listings), { mode: 'pts', goodWhen: 'down' }) : null} />
            <Kpi label="Customer returns" info="Share that the customer received and sent back." value={pct(customerReturnRate(r.listings))} change={p ? change(customerReturnRate(r.listings), customerReturnRate(p.listings), { mode: 'pts', goodWhen: 'down' }) : null} />
            <Kpi label="Return loss" info="Money lost on the items that came back." value={money(s.returnLoss)} change={p ? change(s.returnLoss, p.summary.returnLoss, { goodWhen: 'down' }) : null} />
            <Kpi label="Items that came back" info="Items sent out this month that returned." value={num(s.returnedUnits)} sub={`of ${num(s.dispatchedUnits)} sent out`} />
          </div>

          <Section title="Why items came back" info="Courier could not deliver, against the customer sending it back.">
            <div className="card">
              <SplitBar format={num} parts={[
                { label: 'RTO (not delivered)', value: (r.listings || []).reduce((t, l) => t + (l.rtoUnits || 0), 0) },
                { label: 'Customer returns', value: (r.listings || []).reduce((t, l) => t + (l.customerReturnUnits || 0), 0) },
              ]} />
            </div>
          </Section>

          <Section title="Listings by return rate" info="Worst first. Listings that sent out only a few items are hidden, because one return would make them look terrible.">
            <DataTable
              key={q}
              columns={cols}
              rows={rows}
              rowKey={(l) => `${l.channel}|${l.channelSku}`}
              defaultSort={{ key: 'rate', dir: 'desc' }}
              initialSearch={q}
              searchText={(l) => `${l.channel} ${l.channelSku} ${l.title}`}
              exportName={`returns-${d.month}`}
              empty="No listing sent out enough items"
              maxHeight={640}
              toolbar={
                <label className="inline">
                  <span className="muted small">Hide listings that sent out fewer than</span>
                  <select value={minUnits} onChange={(e) => setMinUnits(Number(e.target.value))} aria-label="Minimum items sent out">
                    {[1, 3, 5, 10, 20].map((n) => <option key={n} value={n}>{n}</option>)}
                  </select>
                </label>
              }
            />
          </Section>
        </>
      )}
    </PageGate>
  )
}
