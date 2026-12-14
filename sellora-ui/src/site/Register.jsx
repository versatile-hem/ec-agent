import { LogoIcon, Wordmark } from '../components/Logo'
import { go } from './route'
import GoogleButton from '../components/GoogleButton'

// The backend has no sign-up endpoint yet, so nothing is sent or saved here.
export default function Register({ onSignedIn }) {
  return (
    <div className="login-page">
      <div className="card login">
        <div className="logo-row">
          <LogoIcon size={44} />
          <Wordmark />
        </div>
        <h2 className="reg-title">Create your Tamqor account</h2>
        <p className="muted">Sign up with your Google account. It takes one click, and there is no password to remember.</p>
        <GoogleButton onSignedIn={onSignedIn} text="signup_with" />
        <p className="muted small">
          By continuing you agree that Tamqor stores the reports you upload so it can work out your profit. Your data is kept apart from every other seller’s.
        </p>
        <p className="muted small">
          Already have an account? <button type="button" className="link" onClick={() => go('/login')}>Log in</button>
        </p>
        <button type="button" className="link" onClick={() => go('/')}>Back to home</button>
      </div>
    </div>
  )
}
