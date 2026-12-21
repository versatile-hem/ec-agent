import { useState } from 'react'
import { updateProfile } from '../../api'

const initials = (p) => (p.name || p.email || '?').split(/[\s@.]+/).filter(Boolean).slice(0, 2).map((w) => w[0].toUpperCase()).join('')
const GSTIN = /^[0-9]{2}[A-Z]{5}[0-9]{4}[A-Z][1-9A-Z]Z[0-9A-Z]$/
const PHONE = /^[+0-9 ()-]{7,20}$/
const when = (iso) => (iso ? new Date(iso).toLocaleDateString('en-IN', { day: 'numeric', month: 'long', year: 'numeric' }) : '–')

export function Avatar({ profile, size = 40 }) {
  const style = { width: size, height: size, fontSize: size * 0.4 }
  return profile.pictureUrl ? (
    <img className="avatar" style={style} src={profile.pictureUrl} alt="" referrerPolicy="no-referrer" />
  ) : (
    <span className="avatar" style={style} aria-hidden="true">{initials(profile)}</span>
  )
}

/** Your own details. The email comes from Google and cannot be changed here. */
export default function ProfilePage({ profile, onProfile }) {
  const [form, setForm] = useState({
    name: profile.name || '',
    businessName: profile.businessName || '',
    gstin: profile.gstin || '',
    phone: profile.phone || '',
  })
  const [busy, setBusy] = useState(false)
  const [msg, setMsg] = useState(null)
  const set = (k) => (e) => {
    setForm({ ...form, [k]: e.target.value })
    setMsg(null)
  }
  const dirty = ['name', 'businessName', 'gstin', 'phone'].some((k) => (form[k] || '') !== (profile[k] || ''))

  async function save(e) {
    e.preventDefault()
    const gstin = form.gstin.trim().toUpperCase()
    if (gstin && !GSTIN.test(gstin)) return setMsg({ ok: false, text: 'GSTIN must be 15 characters, like 07ABCDE1234F1Z5.' })
    if (form.phone.trim() && !PHONE.test(form.phone.trim())) return setMsg({ ok: false, text: 'The phone number looks wrong. Use digits, spaces, + or -.' })
    setBusy(true)
    setMsg(null)
    try {
      const saved = await updateProfile(form)
      onProfile(saved)
      setForm({ name: saved.name || '', businessName: saved.businessName || '', gstin: saved.gstin || '', phone: saved.phone || '' })
      setMsg({ ok: true, text: 'Saved.' })
    } catch (err) {
      setMsg({ ok: false, text: err.message })
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="profile-grid">
      <section className="card profile-card">
        <Avatar profile={profile} size={72} />
        <h3>{profile.name || profile.email}</h3>
        <p className="muted">{profile.businessName || 'Add your business name'}</p>
        <dl className="facts">
          <div><dt>Email</dt><dd>{profile.email}</dd></div>
          <div><dt>Signed in with</dt><dd>{profile.googleLinked ? 'Google' : 'Staff login'}</dd></div>
          <div><dt>Account type</dt><dd>{profile.role === 'ADMIN' ? 'Admin' : 'Seller'}</dd></div>
          <div><dt>Member since</dt><dd>{when(profile.memberSince)}</dd></div>
          <div><dt>Last sign-in</dt><dd>{when(profile.lastLoginAt)}</dd></div>
        </dl>
      </section>

      <form className="card profile-form" method="post" onSubmit={save}>
        <h3>Your details</h3>
        <p className="muted small">Only you can see and change these. They are never shown to other sellers.</p>
        <label>Your name<input value={form.name} onChange={set('name')} autoComplete="name" maxLength={255} /></label>
        <label>Business name<input value={form.businessName} onChange={set('businessName')} autoComplete="organization" maxLength={255} /></label>
        <label>
          GSTIN
          <input value={form.gstin} onChange={set('gstin')} placeholder="07ABCDE1234F1Z5" maxLength={15} style={{ textTransform: 'uppercase' }} />
          <span className="muted small">15 characters. Optional, but the purchase GST you claim depends on it being registered.</span>
        </label>
        <label>Phone<input value={form.phone} onChange={set('phone')} placeholder="+91 98765 43210" autoComplete="tel" maxLength={20} /></label>
        {msg && <div className={`alert ${msg.ok ? 'ok' : 'error'}`} role="status">{msg.text}</div>}
        <div className="form-actions">
          <button type="submit" className="primary" disabled={busy || !dirty}>{busy ? 'Saving…' : 'Save changes'}</button>
        </div>
      </form>
    </div>
  )
}
