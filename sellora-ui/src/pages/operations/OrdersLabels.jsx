// Dispatch & labels: what Flipkart auto-labels is doing right now, and what needs you.
import { useState } from 'react'
import { checkLabelsNow, getLabelDashboard, markLabelReady, openLabelPdf, printAllLabels, reprintLabel, saveLabelSettings } from '../../api'
import { JOB_STATUS, MODES, dispatchByText, summarize, testRunDay } from '../../autolabel/labelStatus'
import useLoad from '../../autolabel/useLoad'
import EnquiryDialog from '../../components/billing/EnquiryDialog'
import DataTable from '../../components/DataTable'
import { useToast } from '../../components/toastContext'
import { Banner, Kpi, Section, Skeleton } from '../../components/ui'
import { link } from '../../site/route'

const ago = (iso) => {
  if (!iso) return 'not yet'
  const m = Math.round((Date.now() - new Date(iso).getTime()) / 60000)
  return m < 1 ? 'just now' : m < 60 ? `${m} min ago` : `${Math.round(m / 60)} h ago`
}

export default function OrdersLabels({ profile }) {
  const toast = useToast()
  const dash = useLoad(getLabelDashboard, 20000)
  const [busy, setBusy] = useState('')
  const [asking, setAsking] = useState(false)

  if (dash.loading && !dash.data) return <Skeleton />
  if (dash.error && !dash.data) return <div className="alert error" role="alert">{dash.error}</div>
  const { settings: s, counts, rows } = dash.data
  const sum = summarize(counts)

  async function act(key, fn, done) {
    setBusy(key)
    try {
      const r = await fn()
      if (done) toast.ok(typeof done === 'function' ? done(r) : done)
      await dash.reload()
    } catch (e) {
      toast.error(e.message)
    } finally {
      setBusy('')
    }
  }

  if (!s.connected) {
    return (
      <>
        <div className="card plan-now info">
          <div>
            <span className="muted small">Flipkart auto-labels</span>
            <h2>Not set up yet</h2>
            <p>Packs your new Flipkart orders, prints the labels and marks them ready to dispatch, so you only look at the exceptions. It starts in a safe test mode that changes nothing on Flipkart. Setup takes about 10 minutes.</p>
            <div className="al-actions">
              <a className="btn primary" href={`#${link('/app/operations/labels-setup')}`}>Set up auto-labels</a>
              <button type="button" onClick={() => setAsking(true)}>Ask us to help</button>
            </div>
          </div>
        </div>
        {asking && <EnquiryDialog kind="AUTOMATION" profile={profile} onClose={() => setAsking(false)} onSent={(phone) => { setAsking(false); toast.ok(`Thank you. We will call you on ${phone}.`) }} />}
      </>
    )
  }

  const mode = MODES[s.mode]?.label || s.mode
  const day = s.mode === 'TEST' && s.enabled ? testRunDay(s.testStartedAt) : null
  const columns = [
    { key: 'shipmentId', label: 'Shipment', render: (r) => <code>{r.shipmentId}</code> },
    { key: 'sku', label: 'Product (SKU)', render: (r) => r.sku || '–' },
    { key: 'qty', label: 'Qty', align: 'right' },
    { key: 'dispatchBy', label: 'Dispatch by', render: (r) => dispatchByText(r.dispatchBy), sortValue: (r) => r.dispatchBy || '', csv: (r) => dispatchByText(r.dispatchBy) },
    { key: 'status', label: 'Status', render: (r) => <StatusCell r={r} />, csv: (r) => JOB_STATUS[r.status]?.label || r.status },
    { key: 'action', label: '', render: (r) => <RowAction r={r} s={s} act={act} busy={busy} /> },
  ]

  return (
    <>
      <div className="al-status">
        <span className={`al-pill ${s.enabled ? 'ok' : 'soft'}`}>{s.enabled ? (s.paused ? `${mode} · paused` : `Mode: ${mode}${day ? ` · day ${day} of 3` : ''}`) : 'Not running'}</span>
        <span className={`al-pill ${s.agentOnline ? 'ok' : 'warn'}`}>{s.agentOnline ? 'Printer online' : s.agentCount ? 'Print app offline' : 'No print app yet'}</span>
        <span className="muted small">Last check {ago(s.lastRunAt)}{s.lastRunMessage ? ` · ${s.lastRunMessage}` : ''}</span>
        <span className="al-grow" />
        <button type="button" disabled={busy === 'check'} onClick={() => act('check', checkLabelsNow, (r) => r.message)}>{busy === 'check' ? 'Checking…' : 'Check now'}</button>
        {s.enabled && <button type="button" onClick={() => act('pause', () => saveLabelSettings({ paused: !s.paused }), s.paused ? 'Resumed' : 'Paused')}>{s.paused ? 'Resume' : 'Pause'}</button>}
        <a className="btn" href={`#${link('/app/operations/labels-setup')}`}>Settings</a>
      </div>

      {!s.enabled && <Banner kind="info" action={<a className="btn primary" href={`#${link('/app/operations/labels-setup')}`}>Finish setup</a>}>Auto-labels is not running yet. Finish the setup to start the test run.</Banner>}
      {s.enabled && s.mode === 'TEST' && (
        <Banner kind="info" action={<a className="btn" href={`#${link('/app/operations/labels-setup')}`}>Switch to Assisted</a>}>
          <b>Test run:</b> nothing has been changed on Flipkart. Tamqor looked at {sum.newOrders} new order{sum.newOrders === 1 ? '' : 's'} and would have packed and printed {sum.wouldPack}.
        </Banner>
      )}
      {s.enabled && s.mode === 'ASSISTED' && sum.labelsReady > 0 && (
        <Banner kind="warn" action={<button type="button" className="primary" disabled={busy === 'print'} onClick={() => act('print', printAllLabels, (r) => `${r.queued} label(s) sent to your printer`)}>Print all ({sum.labelsReady})</button>}>
          {sum.labelsReady} label{sum.labelsReady === 1 ? ' is' : 's are'} ready and waiting for you to print.
        </Banner>
      )}
      {s.enabled && !s.agentOnline && s.mode !== 'TEST' && <Banner kind="warn">The print app is not online, so labels cannot print. Check that the packing-desk computer is on and the print app is running.</Banner>}

      <div className="kpis">
        <Kpi label="New orders" value={sum.newOrders} info="Orders Tamqor has seen that are not finished yet." />
        <Kpi label={s.mode === 'TEST' ? 'Would pack' : 'Labels ready'} value={s.mode === 'TEST' ? sum.wouldPack : sum.labelsReady} info={s.mode === 'TEST' ? 'Orders that have everything needed to be packed. Nothing is packed in a test run.' : 'Packed orders whose label is waiting to print.'} />
        <Kpi label="Printed today" value={dash.data.printedToday} info="Labels that came out of your printer today." />
        <Kpi label="Needs you" value={sum.needsYou} tone={sum.needsYou ? 'neg' : undefined} info="Orders waiting for a box size, held to pack by hand, or that failed." />
      </div>

      <Section title="Shipments" info="Newest first. Click a column to sort. Nothing here leaves your account.">
        <DataTable columns={columns} rows={rows} rowKey={(r) => r.id} defaultSort={{ key: 'dispatchBy', dir: 'asc' }} empty="No orders waiting" emptyText="When Flipkart has new orders, they appear here within a few minutes." exportName="dispatch-and-labels" />
      </Section>
      <p className="muted small">Orders you pack by hand in Flipkart are never touched. Tamqor only handles orders it packs itself.</p>
    </>
  )
}

function StatusCell({ r }) {
  const st = JOB_STATUS[r.status] || { label: r.status, tone: 'soft' }
  return (
    <span className="al-statuscell">
      <span className={`al-pill ${st.tone}`}>{st.label}</span>
      {r.message && <span className="muted small">{r.message}</span>}
    </span>
  )
}

function RowAction({ r, s, act, busy }) {
  const k = `row${r.id}`
  if (r.status === 'NEEDS_INFO') return <a className="btn" href={`#${link('/app/operations/labels-setup')}`}>Fix</a>
  if (r.status === 'PRINTED' && s.dispatchWhen === 'MANUAL') return <button type="button" disabled={busy === k} onClick={() => act(k, () => markLabelReady(r.id), 'Marked ready to dispatch')}>Mark ready</button>
  if (r.hasLabel) {
    return (
      <span className="row-actions">
        <button type="button" onClick={() => openLabelPdf(r.id).catch(() => {})}>Preview</button>
        {['LABEL_READY', 'FAILED', 'PRINTED', 'DISPATCHED'].includes(r.status) && <button type="button" disabled={busy === k} onClick={() => act(k, () => reprintLabel(r.id), 'Sent to your printer again')}>Reprint</button>}
      </span>
    )
  }
  return null
}
