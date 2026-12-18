// Is sign-up open (anyone can start the free trial) or invite-only? The server decides (SIGNUP_ALLOWED_EMAILS),
// so the buttons on the homepage, the Register page and the login hint can never disagree with what really happens.
import { useEffect, useState } from 'react'
import { getGoogleConfig } from '../api'

let cached = null
let pending = null
const load = () => (cached ? Promise.resolve(cached) : (pending ||= getGoogleConfig().then((c) => (cached = c)).catch(() => (cached = { inviteOnly: false }))))

/** { ready, inviteOnly }. Until the server has answered, the open wording is used. */
export function useSignupMode() {
  const [mode, setMode] = useState(cached ? { ready: true, inviteOnly: !!cached.inviteOnly } : { ready: false, inviteOnly: false })
  useEffect(() => {
    let live = true
    load().then((c) => live && setMode({ ready: true, inviteOnly: !!c.inviteOnly }))
    return () => {
      live = false
    }
  }, [])
  return mode
}

/** Where a "get started" button goes, and what it says. */
export const startTarget = (inviteOnly) => (inviteOnly ? '/contact' : '/register')
export const startLabel = (inviteOnly, open = 'Start free trial') => (inviteOnly ? 'Request access' : open)
