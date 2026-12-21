// Automations: the jobs Tamqor can run for you. Only Flipkart auto-labels is available today; the others say so plainly.
import { useState } from 'react'
import { getLabelSettings } from '../../api'
import useLoad from '../../autolabel/useLoad'
import { MODES } from '../../autolabel/labelStatus'
import { link } from '../../site/route'

const CARDS = [
  { id: 'flipkart-labels', group: 'ops', title: 'Flipkart auto-labels', live: true,
    text: 'Packs new orders, prints 4×6 labels and marks them ready to dispatch every few minutes.', tags: ['Flipkart API', 'Label printer', 'Box sizes'] },
  { id: 'meesho-labels', group: 'ops', title: 'Meesho auto-labels', text: 'The same for Meesho orders.', tags: ['Meesho'] },
  { id: 'gst-mail', group: 'finance', title: 'Monthly GST report email', text: 'Your Flipkart GST report, sent to you or your accountant every month.', tags: ['Email'] },
  { id: 'profit-mail', group: 'finance', title: 'Monthly profit email', text: 'Your profit and what changed, in one short email.', tags: ['Email'] },
  { id: 'ad-alerts', group: 'finance', title: 'Ad waste alerts', text: 'Tells you when a listing spends more on ads than it earns.', tags: ['Ads'] },
  { id: 'low-stock', group: 'ops', title: 'Low-stock reorder', text: 'Warns you before a product runs out.', tags: ['Inventory'] },
]

const TABS = [['all', 'All'], ['ops', 'Orders & dispatch'], ['finance', 'Finance'], ['installed', 'Installed']]

export default function Automations() {
  const settings = useLoad(getLabelSettings)
  const [tab, setTab] = useState('all')
  const s = settings.data
  const installed = (c) => c.live && !!s?.connected
  const shown = CARDS.filter((c) => (tab === 'all' ? true : tab === 'installed' ? installed(c) : c.group === tab))
  const nInstalled = CARDS.filter(installed).length

  return (
    <>
      <p className="muted">Switch on the jobs you want. Each one starts in a safe test mode, so nothing changes until you say so.</p>
      <div className="seg" role="tablist" aria-label="Filter automations">
        {TABS.map(([id, label]) => (
          <button key={id} type="button" role="tab" aria-pressed={tab === id} aria-selected={tab === id} onClick={() => setTab(id)}>
            {label}{id === 'installed' ? ` (${nInstalled})` : ''}
          </button>
        ))}
      </div>
      {settings.error && <div className="alert error" role="alert">{settings.error}</div>}
      <div className="auto-grid">
        {shown.length === 0 && <p className="muted">Nothing installed yet.</p>}
        {shown.map((c) => (
          <article key={c.id} className="card auto-card">
            <h3>{c.title}</h3>
            <p className="muted">{c.text}</p>
            <div className="auto-tags">{c.tags.map((t) => <span key={t} className="al-pill soft">{t}</span>)}</div>
            <div className="auto-foot">
              {c.live ? (
                installed(c) ? (
                  <>
                    <span className="al-pill ok">{s.enabled ? MODES[s.mode]?.label : 'Set up'}{s.enabled && s.paused ? ' · paused' : ''}</span>
                    <a className="btn" href={`#${link('/app/operations/orders')}`}>Open</a>
                  </>
                ) : (
                  <a className="btn primary" href={`#${link('/app/operations/labels-setup')}`}>Install</a>
                )
              ) : (
                <span className="al-pill soft">Coming soon</span>
              )}
            </div>
          </article>
        ))}
      </div>
    </>
  )
}
