import { useRef, useState } from 'react'
import { uploadFile } from '../../api'
import { money, monthLabel, num } from '../../format'
import MonthPicker from '../MonthPicker'

// One card per marketplace; each card holds that marketplace's report slots.
const MARKETS = [
  {
    id: 'flipkart',
    name: 'Flipkart',
    blurb: 'Two reports: the seller P&L and the ads report.',
    slots: [
      { id: 'fk-sales', title: 'P&L report', hint: 'The seller P&L report (.xlsx) with the "SKU-level P&L" sheet', channel: 'FLIPKART', type: 'SALES', accept: '.xlsx,application/vnd.openxmlformats-officedocument.spreadsheetml.sheet', ext: 'xlsx' },
      { id: 'fk-ads', title: 'Ads report', hint: 'Ad performance report (.csv)', channel: 'FLIPKART', type: 'ADS', accept: '.csv,text/csv,application/vnd.ms-excel,text/plain', ext: 'csv' },
    ],
  },
  {
    id: 'meesho',
    name: 'Meesho',
    blurb: 'One report: the catalog summary for the month.',
    slots: [{ id: 'meesho', title: 'Catalog summary', hint: 'Catalog summary for the month (.csv)', channel: 'MEESHO', type: 'CATALOG_PROFIT', accept: '.csv,text/csv,application/vnd.ms-excel,text/plain', ext: 'csv' }],
  },
  {
    id: 'amazon',
    name: 'Amazon',
    blurb: 'Amazon support is on the way.',
    soon: true,
    slots: [
      { id: 'az-pay', title: 'Settlement report', hint: 'Your seller payments report for the month' },
      { id: 'az-ads', title: 'Ads report', hint: 'Advertising performance report' },
    ],
  },
]

function Slot({ slot, month, onUploaded, disabled = false }) {
  const input = useRef(null)
  const [file, setFile] = useState(null)
  const [state, setState] = useState({ status: 'idle' })
  const [drag, setDrag] = useState(false)

  async function send(force) {
    setState({ status: 'uploading' })
    try {
      const result = await uploadFile({ file, channel: slot.channel, type: slot.type, month, force })
      setState({ status: 'done', result })
      onUploaded()
    } catch (err) {
      setState({ status: 'error', message: err.message })
    }
  }

  // Check the extension ourselves: the browser's "accept" filter can grey out valid CSVs
  // (for example ones the system tags as an Excel file), and drag and drop ignores it.
  const pick = (f) => {
    if (!f) return
    if (!f.name.toLowerCase().endsWith(`.${slot.ext}`)) {
      setFile(null)
      setState({ status: 'error', message: `This box needs a .${slot.ext} file, but you chose "${f.name}".` })
      return
    }
    setFile(f)
    setState({ status: 'idle' })
  }

  if (disabled) {
    return (
      <div className="slot disabled" aria-disabled="true">
        <h4>{slot.title}</h4>
        <p className="muted small">{slot.hint}</p>
        <div className="drop"><span>Drop the file here or click to choose</span></div>
        <button disabled>Upload for {monthLabel(month)}</button>
      </div>
    )
  }

  return (
    <div className="slot">
      <h4>{slot.title}</h4>
      <p className="muted small">{slot.hint}</p>
      <div
        className={`drop ${drag ? 'over' : ''}`}
        onClick={() => input.current.click()}
        onDragOver={(e) => {
          e.preventDefault()
          setDrag(true)
        }}
        onDragLeave={() => setDrag(false)}
        onDrop={(e) => {
          e.preventDefault()
          setDrag(false)
          pick(e.dataTransfer.files[0])
        }}
      >
        {file ? <strong>{file.name}</strong> : <span>Drop the file here or click to choose</span>}
        <input
          ref={input}
          type="file"
          accept={slot.accept}
          hidden
          onClick={(e) => e.stopPropagation()}
          onChange={(e) => {
            pick(e.target.files[0])
            e.target.value = '' // lets the same file be chosen again
          }}
        />
      </div>

      <button className="primary" disabled={!file || state.status === 'uploading'} onClick={() => send(false)}>
        {state.status === 'uploading' ? 'Uploading…' : `Upload for ${monthLabel(month)}`}
      </button>

      {state.status === 'done' && (
        <div className="alert ok">
          <strong>Uploaded.</strong> {num(state.result.rows)} rows, {num(state.result.totalNetUnits)} net units, settlement{' '}
          {money(state.result.totalSettlement)}
          {Number(state.result.totalAds) > 0 && <>, ads {money(state.result.totalAds)}</>}.
          {state.result.replacedPreviousUpload && <div className="small">This replaced the earlier upload for {monthLabel(month)}.</div>}
          {(state.result.warnings || []).map((w, i) => (
            <div key={i} className="small">⚠ {w}</div>
          ))}
        </div>
      )}
      {state.status === 'error' && (
        <div className="alert error">
          {state.message}
          {state.message.includes('force=true') && (
            <div>
              <button className="link" onClick={() => send(true)}>
                Store it for {monthLabel(month)} anyway
              </button>
            </div>
          )}
        </div>
      )}
    </div>
  )
}

function MarketCard({ market, month, onUploaded }) {
  return (
    <article className={`card market ${market.soon ? 'soon' : ''}`}>
      <header className="market-head">
        <div>
          <h3>{market.name}</h3>
          <p className="muted small">{market.blurb}</p>
        </div>
        {market.soon && <span className="status">Coming soon</span>}
      </header>
      {market.slots.map((slot) => (
        <Slot key={slot.id} slot={slot} month={month} onUploaded={onUploaded} disabled={!!market.soon} />
      ))}
    </article>
  )
}

export default function Upload({ month, onMonthChange, onUploaded }) {
  return (
    <section>
      <div className="upload-month card">
        <div>
          <h2>Which month are these reports for?</h2>
          <p className="muted small">Pick the month and year of the reports you are about to upload. Every upload below is stored under it.</p>
        </div>
        <MonthPicker value={month} onChange={onMonthChange} label="Reporting month" />
      </div>
      <p className="muted">
        Upload each marketplace's reports in its own card. Uploading the same report for the same month again replaces the old one. Then open Finance, P&L to read the report.
      </p>
      <div className="markets">
        {MARKETS.map((m) => (
          <MarketCard key={`${m.id}-${month}`} market={m} month={month} onUploaded={onUploaded} />
        ))}
      </div>
    </section>
  )
}
