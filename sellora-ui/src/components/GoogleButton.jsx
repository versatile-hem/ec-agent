import { useEffect, useRef, useState } from 'react'
import { getGoogleConfig, googleLogin } from '../api'

const SCRIPT = 'https://accounts.google.com/gsi/client'

function loadScript() {
  return new Promise((resolve, reject) => {
    if (window.google?.accounts?.id) return resolve()
    const found = document.querySelector(`script[src="${SCRIPT}"]`)
    const s = found || Object.assign(document.createElement('script'), { src: SCRIPT, async: true, defer: true })
    s.addEventListener('load', () => resolve())
    s.addEventListener('error', () => reject(new Error('Could not load Google sign-in. Check your connection.')))
    if (!found) document.head.appendChild(s)
  })
}

/**
 * "Continue with Google". Google returns a signed token to the page; the server checks it and gives back
 * Tamqor's own session. The page never sees a password, and the server never sees Google's secret.
 */
export default function GoogleButton({ onSignedIn, text = 'continue_with' }) {
  const box = useRef(null)
  const [cfg, setCfg] = useState(null)
  const [error, setError] = useState('')
  const done = useRef(onSignedIn)
  useEffect(() => {
    done.current = onSignedIn
  })

  useEffect(() => {
    let live = true
    getGoogleConfig()
      .then((c) => live && setCfg(c))
      .catch(() => live && setCfg({ enabled: false }))
    return () => {
      live = false
    }
  }, [])

  useEffect(() => {
    if (!cfg?.enabled || !cfg.clientId) return
    let live = true
    loadScript()
      .then(() => {
        if (!live || !box.current) return
        window.google.accounts.id.initialize({
          client_id: cfg.clientId,
          callback: async (resp) => {
            setError('')
            try {
              await googleLogin(resp.credential)
              done.current()
            } catch (e) {
              setError(e.message)
            }
          },
        })
        box.current.innerHTML = ''
        window.google.accounts.id.renderButton(box.current, { theme: 'outline', size: 'large', text, shape: 'pill', width: 300 })
      })
      .catch((e) => live && setError(e.message))
    return () => {
      live = false
    }
  }, [cfg, text])

  if (!cfg) return <div className="google-slot muted small">Loading sign-in…</div>

  return (
    <div className="google-slot">
      {cfg.enabled ? (
        <div ref={box} className="google-btn" />
      ) : (
        <>
          <button type="button" className="google-off" disabled>
            <span className="g-mark" aria-hidden="true">G</span> Continue with Google
          </button>
          <p className="muted small">Google sign-in is not switched on yet. It needs the Google client ID in the server settings.</p>
        </>
      )}
      {cfg.inviteOnly && <p className="muted small">Tamqor is invite-only for now. Use the Google account you were invited with.</p>}
      {error && <div className="alert error" role="alert">{error}</div>}
    </div>
  )
}
