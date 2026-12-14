import { useEffect, useMemo, useState } from 'react'
import { downloadExcel, getReport } from '../../api'
import { money, money2, num, pct, tone } from '../../format'
import { Channel } from '../Badges'
import { EmptyState, Loading } from '../Wedges'
import Table from '../Table'
import InfoTip from '../InfoTip'
import MapDialog, { UnmappedPill } from '../MapDialog'
import Dubsar from './Dubsar'
import { GLOSSARY } from '../../glossary'

const KPIS = [
  ['netUnits', 'Net units', num],
  ['salesAmount', 'Sales', money],
  ['settlement', 'Settlement', money],
  ['ads', 'Ads', money],
  ['outputGst', 'Output GST', money],
  ['productCost', 'Product cost', money],
  ['profit', 'Profit', money],
]

export default function Report({ month, refreshKey, onChanged }) {
  const [report, setReport] = useState(null)
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(false)
  const [q, setQ] = useState('')
  const [channel, setChannel] = useState('ALL')
  const [onlyIssues, setOnlyIssues] = useState(false)
  const [mapTarget, setMapTarget] = useState(null)

  useEffect(() => {
    let live = true
    setLoading(true)
    setError('')
    getReport(month)
      .then((r) => live && setReport(r))
      .catch((e) => live && setError(e.message))
      .finally(() => live && setLoading(false))
    return () => {
      live = false
    }
  }, [month, refreshKey])

  const listings = useMemo(() => {
    if (!report) return []
    const needle = q.trim().toLowerCase()
    return report.listings
      .filter((l) => channel === 'ALL' || l.channel === channel)
      .filter((l) => !onlyIssues || l.issues.length > 0)
      .filter((l) => !needle || l.channelSku.toLowerCase().includes(needle) || (l.title || '').toLowerCase().includes(needle))
  }, [report, q, channel, onlyIssues])

  if (loading && !report) return <Loading text="Loading report" />
  if (error) return <div className="alert error">{error}</div>
  if (!report) return null

  const s = report.summary
  const channels = Object.entries(report.byChannel).map(([name, v]) => ({ channel: name, ...v }))
  const noData = report.listings.length === 0
  // the needs-attention rows carry no product name, so look it up from the full listing data
  const mappedByKey = new Map(report.listings.map((l) => [`${l.channel}|${l.channelSku}`, l.mappedTo]))

  return (
    <section>
      <div className="row between">
        <h2>{report.month}</h2>
        <button onClick={() => downloadExcel(month).catch((e) => setError(e.message))}>Download Excel</button>
      </div>

      {noData ? (
        <div className="card">
          <EmptyState title={`No data for ${month} yet`} text="Upload the Flipkart and Meesho reports first." />
        </div>
      ) : (
        <>
          {!s.complete && (
            <div className="alert warn">
              <strong>This report is not complete.</strong> {s.listingsUnmapped} listings are not mapped to a product and some products have no cost, so their profit is
              overstated. See "Needs attention" below.
            </div>
          )}

          <Dubsar key={month} month={month} />

          <div className="kpis">
            {KPIS.map(([key, label, fmt]) => (
              <div key={key} className={`kpi ${key === 'profit' ? tone(s[key]) : ''}`}>
                <div className="kpi-label">
                  {label}
                  <InfoTip text={GLOSSARY[key]} label={label} />
                </div>
                <div className="kpi-value">{fmt(s[key])}</div>
                {key === 'profit' && s.salesAmount > 0 && (
                  <span className={`pill ${s.profit < 0 ? 'neg' : 'pos'}`}>
                    {s.profit < 0 ? '▼' : '▲'} {pct(Math.abs((s.profit / s.salesAmount) * 100))} of sales
                  </span>
                )}
              </div>
            ))}
          </div>

          <h3>By channel</h3>
          <Table
            rowKey={(r) => r.channel}
            columns={[
              { key: 'channel', label: 'Channel', align: 'left', render: (r) => <Channel channel={r.channel} /> },
              { key: 'dispatchedUnits', label: 'Dispatched', render: (r) => num(r.dispatchedUnits) },
              { key: 'returnedUnits', label: 'Returned', render: (r) => num(r.returnedUnits) },
              { key: 'netUnits', label: 'Net units', render: (r) => num(r.netUnits) },
              { key: 'salesAmount', label: 'Sales', render: (r) => money(r.salesAmount) },
              { key: 'settlement', label: 'Settlement', render: (r) => money(r.settlement) },
              { key: 'ads', label: 'Ads', render: (r) => money(r.ads) },
              { key: 'outputGst', label: 'Output GST', render: (r) => money(r.outputGst) },
              { key: 'productCost', label: 'Cost', render: (r) => money(r.productCost) },
              { key: 'profit', label: 'Profit', render: (r) => <b className={tone(r.profit)}>{money(r.profit)}</b> },
            ]}
            rows={channels}
          />

          <h3>By product</h3>
          <Table
            rowKey={(r) => r.itemSku}
            defaultSort={{ key: 'profit', dir: 'asc' }}
            columns={[
              { key: 'itemSku', label: 'Product', align: 'left' },
              { key: 'unitsSold', label: 'Units', render: (r) => num(Number(r.unitsSold)) },
              { key: 'costPrice', label: 'Cost / unit', render: (r) => money2(r.costPrice) },
              { key: 'settlement', label: 'Settlement', render: (r) => money(r.settlement) },
              { key: 'ads', label: 'Ads', render: (r) => money(r.ads) },
              { key: 'outputGst', label: 'Output GST', render: (r) => money(r.outputGst) },
              { key: 'productCost', label: 'Cost', render: (r) => money(r.productCost) },
              { key: 'profit', label: 'Profit', render: (r) => <b className={tone(r.profit)}>{money(r.profit)}</b> },
              { key: 'profitPerUnit', label: 'Per unit', render: (r) => <span className={tone(r.profitPerUnit)}>{money2(r.profitPerUnit)}</span> },
            ]}
            rows={report.products}
          />

          <h3>By listing</h3>
          <div className="filters">
            <input placeholder="Search SKU or title" value={q} onChange={(e) => setQ(e.target.value)} />
            <select value={channel} onChange={(e) => setChannel(e.target.value)}>
              <option value="ALL">All channels</option>
              <option value="FLIPKART">Flipkart</option>
              <option value="MEESHO">Meesho</option>
            </select>
            <label className="check">
              <input type="checkbox" checked={onlyIssues} onChange={(e) => setOnlyIssues(e.target.checked)} /> Only needs attention
            </label>
            <span className="muted small">{listings.length} listings</span>
          </div>
          <Table
            rowKey={(r) => `${r.channel}|${r.channelSku}`}
            defaultSort={{ key: 'profit', dir: 'asc' }}
            columns={[
              { key: 'channel', label: 'Channel', align: 'left', render: (r) => <Channel channel={r.channel} /> },
              { key: 'channelSku', label: 'Listing', align: 'left' },
              { key: 'mappedTo', label: 'Product', align: 'left', render: (r) => r.mappedTo || <UnmappedPill onClick={() => setMapTarget(r)} /> },
              { key: 'dispatchedUnits', label: 'Dispatched', render: (r) => num(r.dispatchedUnits) },
              { key: 'netUnits', label: 'Net', render: (r) => num(r.netUnits) },
              { key: 'salesAmount', label: 'Sales', render: (r) => money(r.salesAmount) },
              { key: 'settlement', label: 'Settlement', render: (r) => money(r.settlement) },
              { key: 'ads', label: 'Ads', render: (r) => money(r.ads) },
              { key: 'gstRate', label: 'GST %', render: (r) => (r.gstRate == null ? '–' : `${r.gstRate}%`) },
              { key: 'outputGst', label: 'GST', render: (r) => money(r.outputGst) },
              { key: 'productCost', label: 'Cost', render: (r) => money(r.productCost) },
              { key: 'profit', label: 'Profit', render: (r) => <b className={tone(r.profit)}>{money(r.profit)}</b> },
              { key: 'marginPercent', label: 'Margin', render: (r) => <span className={tone(r.marginPercent)}>{pct(r.marginPercent)}</span> },
            ]}
            rows={listings}
          />

          {report.needsAttention.length > 0 && (
            <>
              <h3>Needs attention ({report.needsAttention.length})</h3>
              <Table
                rowKey={(r) => `${r.channel}|${r.channelSku}`}
                defaultSort={{ key: 'netUnits', dir: 'desc' }}
                columns={[
                  { key: 'channel', label: 'Channel', align: 'left', render: (r) => <Channel channel={r.channel} /> },
                  { key: 'channelSku', label: 'Listing', align: 'left' },
                  { key: 'netUnits', label: 'Net units', render: (r) => num(r.netUnits) },
                  { key: 'profit', label: 'Profit', render: (r) => money(r.profit) },
                  { key: 'mappedTo', label: 'Product', align: 'left', render: (r) => mappedByKey.get(`${r.channel}|${r.channelSku}`) || <UnmappedPill onClick={() => setMapTarget(r)} /> },
                  { key: 'issues', label: 'Issue', align: 'left', render: (r) => r.issues.join('; ') },
                ]}
                rows={report.needsAttention}
              />
            </>
          )}

          <h3>Files used</h3>
          <Table
            columns={[
              { key: 'channel', label: 'Channel', align: 'left' },
              { key: 'reportType', label: 'Type', align: 'left' },
              { key: 'fileName', label: 'File', align: 'left' },
              { key: 'rows', label: 'Rows', render: (r) => num(r.rows) },
              { key: 'uploadedAt', label: 'Uploaded', align: 'left', render: (r) => new Date(r.uploadedAt).toLocaleString() },
            ]}
            rows={report.uploads}
          />
        </>
      )}
      {mapTarget && <MapDialog listing={mapTarget} onClose={() => setMapTarget(null)} onSaved={() => onChanged?.()} />}
    </section>
  )
}
