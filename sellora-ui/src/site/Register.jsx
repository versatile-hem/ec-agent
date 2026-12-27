import { LogoIcon, Wordmark } from '../components/Logo'
import { COMPANY } from './company'
import { go } from './route'
import GoogleButton from '../components/GoogleButton'
import { useSignupMode } from './signup'

// Sign-up is Google sign-in: the first time a Google account signs in, the account is created, with a 15 day trial of order and label automation.
// When the server is invite-only, only invited Google accounts get in, and this page says so before they try.
export default function Register({ onSignedIn }) {
  const { inviteOnly } = useSignupMode()
  return (
    <div className="login-page">
      <div className="card login">
        <div className="logo-row">
          <LogoIcon size={44} />
          <Wordmark />
        </div>
        <h2 className="reg-title">Create your Tamqor account</h2>
        {inviteOnly ? (
          <div className="alert">
            Tamqor is invite-only for now. If you were invited, sign in below with the Google account we have. Otherwise, <button type="button" className="link" onClick={() => go('/contact')}>request access</button> and we will get back to you.
          </div>
        ) : (
          <p className="muted">Sign up with your Google account. It takes one click, there is no password to remember, and the profit calculator is free from the first minute.</p>
        )}
        <GoogleButton onSignedIn={onSignedIn} text="signup_with" />
        <p className="muted small">
          By continuing you agree to our <a href="#/terms">Terms</a> and <a href="#/privacy">Privacy Policy</a>. Tamqor stores the reports you upload so it can work out your profit, and keeps your data apart from every other seller’s.
        </p>
        <p className="muted small">
          Already have an account? <button type="button" className="link" onClick={() => go('/login')}>Log in</button>
        </p>
        {COMPANY.email && <p className="muted small">Need help? <a href={`mailto:${COMPANY.email}`}>{COMPANY.email}</a></p>}
        <button type="button" className="link" onClick={() => go('/')}>Back to home</button>
      </div>
    </div>
  )
}
