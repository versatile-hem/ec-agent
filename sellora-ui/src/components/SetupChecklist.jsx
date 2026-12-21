import { useEffect, useState } from 'react'
import { getCosts } from '../api'
import { link } from '../site/route'
import { setSampleMode, useSampleMode } from '../sample/sampleMode'
import { useMonths } from '../state/reports'

/**
 * Three steps for a new seller, ticked off from what is really in their account, and a button to look around with
 * made-up figures first. Hidden once all three are done, and while sample data is showing (the sample banner takes over).
 */
export default function SetupChecklist({ hasData }) {
  const sample = useSampleMode()
  const { months, loading } = useMonths()
  const [costs, setCosts] = useState(null)

  useEffect(() => {
    if (sample) return undefined
    let live = true
    getCosts().then((c) => live && setCosts(c.length)).catch(() => live && setCosts(0))
    return () => {
      live = false
    }
  }, [sample])

  if (sample || loading || costs == null) return null
  const hasCosts = costs > 0
  const hasUploads = months.length > 0
  const sees = hasCosts && hasUploads && hasData
  if (sees) return null

  const steps = [
    { done: hasCosts, title: 'Add your products and costs', text: 'What each product costs you to buy and pack. You enter it once.', to: '/app/catalogue/products', cta: hasCosts ? 'Review products' : 'Add products' },
    { done: hasUploads, title: 'Upload last month’s reports', text: 'The Flipkart P&L, Flipkart ads and Meesho catalog files you already download.', to: '/app/upload', cta: hasUploads ? 'Upload more' : 'Upload reports' },
    { done: sees, title: 'See your profit', text: 'Profit per listing and per product, after fees, returns, ads and GST.', to: '/app/finance/pnl', cta: 'Open the P&L', locked: !(hasCosts && hasUploads) },
  ]
  const doneCount = steps.filter((s) => s.done).length

  return (
    <section className="card setup" aria-label="Get set up">
      <div className="setup-head">
        <div>
          <h2>Get set up in three steps</h2>
          <p className="muted">{doneCount} of 3 done. It takes about ten minutes the first time.</p>
        </div>
        <button type="button" onClick={() => setSampleMode(true)}>View with sample data</button>
      </div>
      <ol className="setup-steps">
        {steps.map((s, i) => (
          <li key={s.title} className={s.done ? 'done' : ''}>
            <span className="setup-mark" aria-hidden="true">{s.done ? '✓' : i + 1}</span>
            <div>
              <b>{s.title}</b>
              <p className="muted small">{s.text}</p>
            </div>
            {s.locked ? <span className="muted small">Do steps 1 and 2 first</span> : <a className={`btn ${!s.done && !steps.slice(0, i).some((x) => !x.done) ? 'primary' : ''}`} href={`#${link(s.to)}`}>{s.cta}</a>}
          </li>
        ))}
      </ol>
      <p className="muted small">Sample data is made up and only for looking around. It is never saved, and your own numbers are not touched.</p>
    </section>
  )
}
