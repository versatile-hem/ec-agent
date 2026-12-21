import { useEffect, useRef, useState } from 'react'
import { sendEnquiry } from '../../api'

const TEAM = ['Just me', '2 to 5 people', '6 to 25 people', 'More than 25']

/**
 * A short form that tells us someone wants to talk: kind 'ENTERPRISE' (a bigger plan) or 'UPGRADE' (switch Pro on).
 * Until online payment exists, we call back, take the payment by UPI or bank transfer, and switch the plan on.
 */
export default function EnquiryDialog({ kind, profile, onClose, onSent }) {
  const enterprise = kind === 'ENTERPRISE'
  const automation = kind === 'AUTOMATION'
  const ref = useRef(null)
  const [phone, setPhone] = useState(profile?.phone || '')
  const [company, setCompany] = useState(profile?.businessName || '')
  const [team, setTeam] = useState(TEAM[0])
  const [message, setMessage] = useState('')
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState('')

  useEffect(() => {
    const d = ref.current
    if (d && !d.open) d.showModal()
  }, [])

  const valid = phone.trim().length >= 8

  async function send() {
    setBusy(true)
    setError('')
    try {
      await sendEnquiry({ kind, phone: phone.trim(), company: company.trim(), teamSize: enterprise ? team : null, message: message.trim() })
      onSent(phone.trim())
    } catch (e) {
      setError(e.message)
      setBusy(false)
    }
  }

  return (
    <dialog ref={ref} className="dialog" onClose={onClose} onClick={(e) => e.target === ref.current && onClose()} aria-labelledby="enq-title">
      <div className="dialog-body">
        <header className="dialog-head">
          <div>
            <h2 id="enq-title">{enterprise ? 'Talk to us about Enterprise' : automation ? 'Set up order and label automation' : 'Switch on the Pro plan'}</h2>
            <p className="muted small">
              {enterprise
                ? 'Tell us a little about your business and we will call you to understand what you need.'
                : automation
                  ? 'We will call you to understand how you pack and print today, then install and connect the automation with you.'
                  : 'We will call you, take the payment by UPI or bank transfer, and switch Pro on the same day. Online payment is coming soon.'}
            </p>
          </div>
          <button type="button" className="ghost" onClick={onClose} aria-label="Close">✕</button>
        </header>

        <div className="form-grid">
          <label>
            Phone number to reach you on
            <input type="tel" value={phone} onChange={(e) => setPhone(e.target.value)} placeholder="+91 98765 43210" autoFocus />
          </label>
          <label>
            Business name {enterprise ? '' : '(optional)'}
            <input value={company} onChange={(e) => setCompany(e.target.value)} />
          </label>
          {enterprise && (
            <label>
              Team size
              <select value={team} onChange={(e) => setTeam(e.target.value)}>
                {TEAM.map((t) => <option key={t}>{t}</option>)}
              </select>
            </label>
          )}
        </div>
        <label>
          {enterprise ? 'What do you need? (optional)' : automation ? 'Which marketplaces, and which label printer? (optional)' : 'Anything we should know? (optional)'}
          <textarea rows={3} value={message} onChange={(e) => setMessage(e.target.value)} maxLength={2000}
            placeholder={enterprise ? 'For example: four channels, an accountant who needs access, a custom report' : automation ? 'For example: Flipkart and Meesho, TSC TE244' : ''} />
        </label>
        {error && <div className="alert error">{error}</div>}
        <footer className="dialog-foot">
          <button type="button" onClick={onClose}>Cancel</button>
          <button type="button" className="primary" disabled={!valid || busy} onClick={send}>{busy ? 'Sending…' : 'Send request'}</button>
        </footer>
      </div>
    </dialog>
  )
}
