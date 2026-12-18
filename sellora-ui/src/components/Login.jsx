import { useState } from 'react'
import { login } from '../api'
import { LogoIcon, Wordmark } from './Logo'
import { COMPANY } from '../site/company'
import { go } from '../site/route'
import GoogleButton from './GoogleButton'

export default function Login({ onLoggedIn }) {
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)

  // The browser must never send this form itself: a plain submit puts the fields in the web address. Our code
  // handles every submit (and the form is method="post" as a second guard, so even then nothing lands in the address).
  async function submit(e) {
    e.preventDefault()
    setBusy(true)
    setError('')
    try {
      await login(username.trim(), password)
      onLoggedIn()
    } catch (err) {
      setError(err.message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <div className="login-page">
      <form className="card login" method="post" action="#/login" onSubmit={submit}>
        <div className="logo-row">
          <LogoIcon size={44} />
          <Wordmark />
        </div>
        <p className="muted">The AI commerce OS for sellers. Log in to continue.</p>
        <GoogleButton onSignedIn={onLoggedIn} text="signin_with" />
        <div className="or"><span>or use a staff login</span></div>
        <label>
          Username
          <input value={username} onChange={(e) => setUsername(e.target.value)} autoFocus autoComplete="username" required />
        </label>
        <label>
          Password
          <input type="password" value={password} onChange={(e) => setPassword(e.target.value)} autoComplete="current-password" required />
        </label>
        {error && <div className="alert error">{error}</div>}
        <button className="primary" disabled={busy}>
          {busy ? 'Logging in…' : 'Log in'}
        </button>
        <p className="muted small">
          New to Tamqor? <button type="button" className="link" onClick={() => go('/register')}>Register</button>
        </p>
        {COMPANY.email && <p className="muted small">Need help? <a href={`mailto:${COMPANY.email}`}>{COMPANY.email}</a></p>}
        <button type="button" className="link" onClick={() => go('/')}>Back to home</button>
      </form>
    </div>
  )
}
