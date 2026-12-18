// Orders & labels: what the order and label automation does, whether it is set up for this seller, and how to ask for it.
// It runs on a computer at the packing desk (it needs the label printer), so it is installed with the seller, and there
// is no live order feed in this page yet. Nothing here pretends otherwise.
import { useState } from 'react'
import EnquiryDialog from '../../components/billing/EnquiryDialog'
import { useToast } from '../../components/toastContext'
import { Section } from '../../components/ui'
import { AUTOMATION } from '../../site/content'

export default function OrdersLabels({ profile }) {
  const toast = useToast()
  const [asking, setAsking] = useState(false)
  return (
    <>
      <div className="card plan-now info">
        <div>
          <span className="muted small">Order and label automation</span>
          <h2>Not set up yet</h2>
          <p>It runs at your packing desk, next to your label printer, so we install and connect it with you. It is in early access, and we add sellers one by one.</p>
          <button type="button" className="primary" onClick={() => setAsking(true)}>{AUTOMATION.cta}</button>
        </div>
      </div>

      <Section title="What it does" info="Each step runs on its own every few minutes. You only hear from it when something needs you.">
        <ol className="steps">
          {AUTOMATION.steps.map((st, i) => (
            <li key={st.title} className="card">
              <span className="step-n">{i + 1}</span>
              <h3>{st.title}</h3>
              <p className="muted">{st.text}</p>
            </li>
          ))}
        </ol>
      </Section>

      <Section title="What you need">
        <div className="card">
          <ul className="plain-list">
            <li>A computer at your packing desk that stays on during working hours.</li>
            <li>Your label printer connected to it. We have tested it with TSC thermal printers.</li>
            <li>Your Flipkart seller API access and, for Meesho, your seller login. We help you set these up. They are kept on your own computer, not in your Tamqor account.</li>
          </ul>
          <p className="muted small">Order and label automation is separate from the profit reports. Your P&amp;L works with or without it.</p>
        </div>
      </Section>

      {asking && (
        <EnquiryDialog
          kind="AUTOMATION"
          profile={profile}
          onClose={() => setAsking(false)}
          onSent={(phone) => {
            setAsking(false)
            toast.ok(`Thank you. We will call you on ${phone}.`)
          }}
        />
      )}
    </>
  )
}
