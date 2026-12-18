// Staff only: who has signed up, what plan they are on, and the requests to talk to us. Switching a plan on by hand
// (after a payment arrives) is a button here until online payment exists.
import { useEffect, useState } from 'react'
import { getAdminAccounts, getAdminEnquiries, markEnquiryDone, setAccountPlan } from '../api'
import DataTable from '../components/DataTable'
import { useToast } from '../components/toastContext'
import { Section } from '../components/ui'
import { fmtDate, nextPaidUntil } from '../lib/plans'

export default function AdminAccounts({ profile }) {
  const toast = useToast()
  const [accounts, setAccounts] = useState(null)
  const [enquiries, setEnquiries] = useState([])
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(null)

  const [tick, setTick] = useState(0)
  const load = () => setTick((t) => t + 1)
  useEffect(() => {
    if (profile?.role !== 'ADMIN') return undefined
    let live = true
    Promise.all([getAdminAccounts(), getAdminEnquiries()])
      .then(([a, e]) => {
        if (!live) return
        setAccounts(a)
        setEnquiries(e)
        setError('')
      })
      .catch((err) => live && setError(err.message))
    return () => {
      live = false
    }
  }, [tick, profile])

  if (profile?.role !== 'ADMIN') return <div className="alert warn">This page is for staff only.</div>
  if (error) return <div className="alert error">{error}</div>
  if (!accounts) return <p className="muted">Loading…</p>

  async function change(a, label, body) {
    setBusy(a.id)
    try {
      await setAccountPlan(a.id, body)
      toast.ok(`${a.email}: ${label}`)
      load()
    } catch (err) {
      toast.error(err.message)
    } finally {
      setBusy(null)
    }
  }
  const addPro = (a) => {
    const until = nextPaidUntil(a.subscription.paidUntil, new Date(), 1)
    return change(a, `Pro until ${fmtDate(until)}`, { plan: 'PRO', paidUntil: until.toISOString() })
  }
  const extendTrial = (a) => {
    const base = a.subscription.trialEndsAt && new Date(a.subscription.trialEndsAt) > new Date() ? new Date(a.subscription.trialEndsAt) : new Date()
    const until = new Date(base.getTime() + 7 * 86400000)
    return change(a, `trial until ${fmtDate(until)}`, { plan: 'TRIAL', trialEndsAt: until.toISOString() })
  }

  const sellers = accounts.filter((a) => a.role !== 'ADMIN')
  const columns = [
    { key: 'email', label: 'Account', align: 'left', render: (a) => <><b>{a.email}</b><div className="muted small">{[a.name, a.businessName].filter(Boolean).join(' · ')}</div></> },
    { key: 'plan', label: 'Plan', align: 'left', sortValue: (a) => a.subscription.plan, render: (a) => a.subscription.plan },
    { key: 'status', label: 'Status', align: 'left', sortValue: (a) => a.subscription.status, render: (a) => <span className={`pill ${a.subscription.status === 'EXPIRED' ? 'neg' : ''}`}>{a.subscription.status.toLowerCase()}</span> },
    { key: 'until', label: 'Until', align: 'left', sortValue: (a) => a.subscription.paidUntil || a.subscription.trialEndsAt || '', render: (a) => fmtDate(a.subscription.plan === 'TRIAL' ? a.subscription.trialEndsAt : a.subscription.paidUntil) },
    { key: 'createdAt', label: 'Joined', align: 'left', sortValue: (a) => a.createdAt, render: (a) => fmtDate(a.createdAt) },
    { key: 'lastLoginAt', label: 'Last sign-in', align: 'left', sortValue: (a) => a.lastLoginAt || '', render: (a) => fmtDate(a.lastLoginAt) },
    {
      key: 'actions', label: '', csv: () => '',
      render: (a) => (
        <div className="row-actions">
          <button className="small" disabled={busy === a.id} onClick={() => addPro(a)}>Pro +1 month</button>
          <button className="small" disabled={busy === a.id} onClick={() => extendTrial(a)}>Trial +7 days</button>
          <button className="small" disabled={busy === a.id} onClick={() => change(a, 'Enterprise, open-ended', { plan: 'ENTERPRISE' })}>Enterprise</button>
        </div>
      ),
    },
  ]
  const enquiryColumns = [
    { key: 'createdAt', label: 'When', align: 'left', sortValue: (e) => e.createdAt, render: (e) => fmtDate(e.createdAt) },
    { key: 'kind', label: 'Asking for', align: 'left', render: (e) => (e.kind === 'ENTERPRISE' ? 'Enterprise' : e.kind === 'AUTOMATION' ? 'Order & label automation' : 'Switch on Pro') },
    { key: 'email', label: 'Who', align: 'left', render: (e) => <><b>{e.email}</b><div className="muted small">{e.company}{e.teamSize ? ` · ${e.teamSize}` : ''}</div></> },
    { key: 'phone', label: 'Phone', align: 'left' },
    { key: 'message', label: 'Note', align: 'left' },
    { key: 'status', label: 'Status', align: 'left' },
    {
      key: 'done', label: '', csv: () => '',
      render: (e) => (e.status === 'NEW' ? <button className="small" onClick={async () => { await markEnquiryDone(e.id); load() }}>Mark done</button> : null),
    },
  ]

  return (
    <>
      <Section title={`Requests to talk to us (${enquiries.filter((e) => e.status === 'NEW').length} new)`} info="People who asked to switch Pro on or to talk about Enterprise. Call them, take the payment, then switch the plan on below.">
        <DataTable columns={enquiryColumns} rows={enquiries} rowKey={(e) => e.id} empty="No requests yet" search={false} defaultSort={{ key: 'createdAt', dir: 'desc' }} />
      </Section>
      <Section title={`Seller accounts (${sellers.length})`} info="Every seller who has signed in. Pro +1 month adds a month to the end of the current period, or to today if it ran out.">
        <DataTable columns={columns} rows={sellers} rowKey={(a) => a.id} empty="No sellers yet" exportName="tamqor-accounts" defaultSort={{ key: 'createdAt', dir: 'desc' }} />
      </Section>
    </>
  )
}
