// Plan & billing: where the seller is today, what Pro costs, and how to switch it on or talk to us about Enterprise.
import { useState } from 'react'
import EnquiryDialog from '../components/billing/EnquiryDialog'
import { useToast } from '../components/toastContext'
import { Section } from '../components/ui'
import { describePlan, GST_PERCENT, priceWithGst, PRO_PRICE, TRIAL_DAYS } from '../lib/plans'
import { COMPANY } from '../site/company'
import { useSubscription } from '../state/subscription'

const rupees = (n) => `₹${n.toLocaleString('en-IN', { minimumFractionDigits: n % 1 ? 2 : 0, maximumFractionDigits: 2 })}`

export default function Billing({ profile }) {
  const toast = useToast()
  const { sub, error, loading } = useSubscription()
  const [asking, setAsking] = useState(null) // 'UPGRADE' | 'ENTERPRISE'
  const d = describePlan(sub)
  const price = sub?.proPriceRupees ?? PRO_PRICE
  const gst = sub?.gstPercent ?? GST_PERCENT
  const days = sub?.trialDays ?? TRIAL_DAYS
  const onPro = sub?.plan === 'PRO' && sub?.status === 'ACTIVE'
  const onEnterprise = sub?.plan === 'ENTERPRISE' && sub?.status === 'ACTIVE'

  if (error) return <div className="alert error">Could not load your plan: {error}</div>
  if (loading || !sub) return <p className="muted">Loading your plan…</p>

  return (
    <>
      <div className={`card plan-now ${d.tone}`}>
        <div>
          <span className="muted small">Your plan</span>
          <h2>{d.headline}</h2>
          <p>{d.detail}</p>
          {sub.status === 'EXPIRED' && (
            <p className="muted small">The profit calculator is free and keeps working: upload reports, set costs, map listings and download everything. Only order and label automation is paused until you choose Pro.</p>
          )}
        </div>
      </div>

      <Section title="Plans" info="The profit calculator is free for everyone. Pro adds order and label automation. Prices are per month in rupees and GST is added to Pro. Nothing is deleted if a plan ends.">
        <div className="bill-plans">
          <article className={`card bill-plan ${!onPro && !onEnterprise ? 'current' : ''}`}>
            <h3>Free</h3>
            <p className="bill-price"><b>Free</b> <span className="muted">forever</span></p>
            <ul>
              <li>Flipkart and Meesho profit by listing and by product</li>
              <li>Ads check: listings where ads cost more than they earn</li>
              <li>Costs, GST and expenses worked into every figure</li>
              <li>Month and financial-year trends</li>
              <li>Excel download of every report</li>
              <li>No card needed</li>
            </ul>
            <button disabled>{!onPro && !onEnterprise ? 'Your current plan' : 'Always included'}</button>
          </article>

          <article className={`card bill-plan featured ${onPro ? 'current' : ''}`}>
            <span className="status live">Most popular</span>
            <h3>Pro</h3>
            <p className="bill-price"><b>{rupees(price)}</b> <span className="muted">/ month + {gst}% GST</span></p>
            <p className="muted small">{rupees(priceWithGst(price, gst))} a month with GST.</p>
            <ul>
              <li>Everything in Free</li>
              <li>Orders picked up and Meesho orders accepted for you</li>
              <li>Flipkart and Meesho labels made and printed in batches</li>
              <li>Dispatch marked, with an alert if anything fails</li>
              <li>{days} days free to try, no card needed</li>
            </ul>
            {onPro
              ? <button disabled>Your current plan</button>
              : <button className="primary" onClick={() => setAsking('UPGRADE')}>{sub.plan === 'PRO' ? 'Renew Pro' : 'Switch on Pro'}</button>}
          </article>

          <article className={`card bill-plan ${onEnterprise ? 'current' : ''}`}>
            <h3>Enterprise</h3>
            <p className="bill-price"><b>Let’s talk</b></p>
            <ul>
              <li>Everything in Pro</li>
              <li>Help setting up your catalogue and costs</li>
              <li>Priority support</li>
              <li>Other needs, such as more channels or team access, as we agree</li>
            </ul>
            {onEnterprise
              ? <button disabled>Your current plan</button>
              : <button onClick={() => setAsking('ENTERPRISE')}>Talk to us</button>}
          </article>
        </div>
        <p className="muted small">
          Online card and UPI payment is coming. Until then, ask for Pro and we will call you, take the payment by UPI or bank transfer, and switch it on the same day.
          {COMPANY.email && <> Questions about plans or invoices? Write to <a href={`mailto:${COMPANY.email}`}>{COMPANY.email}</a>.</>}
        </p>
      </Section>

      {asking && (
        <EnquiryDialog
          kind={asking}
          profile={profile}
          onClose={() => setAsking(null)}
          onSent={(phone) => {
            setAsking(null)
            toast.ok(`Thank you. We will call you on ${phone}.`)
          }}
        />
      )}
    </>
  )
}
