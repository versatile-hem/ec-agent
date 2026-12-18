import { useEffect, useState } from 'react'
import { getToken, setToken } from './api'
import AppShell from './app/AppShell'
import Login from './components/Login'
import Landing from './site/Landing'
import { Contact, Privacy, Refunds, Terms } from './site/legal'
import Register from './site/Register'
import Try from './site/Try'
import { go, useRoute } from './site/route'
import './site/site.css'

const THEME_KEY = 'tamqor_theme'
const systemTheme = () => (window.matchMedia?.('(prefers-color-scheme: dark)').matches ? 'dark' : 'light')

/** Routes: / landing, /login, /register, /app and everything under it (needs a login). */
export default function Root() {
  const route = useRoute()
  const [signedIn, setSignedIn] = useState(!!getToken())
  const [theme, setTheme] = useState(() => localStorage.getItem(THEME_KEY) || systemTheme())

  useEffect(() => {
    document.documentElement.dataset.theme = theme
  }, [theme])
  // follow the operating system until the user picks a theme by hand
  useEffect(() => {
    const mq = window.matchMedia?.('(prefers-color-scheme: dark)')
    if (!mq) return
    const onChange = () => !localStorage.getItem(THEME_KEY) && setTheme(systemTheme())
    mq.addEventListener('change', onChange)
    return () => mq.removeEventListener('change', onChange)
  }, [])
  // an expired or rejected token sends the user to the login page
  useEffect(() => {
    const out = () => {
      setSignedIn(false)
      go('/login')
    }
    window.addEventListener('pnl-logout', out)
    return () => window.removeEventListener('pnl-logout', out)
  }, [])

  const toggleTheme = () => {
    const next = theme === 'dark' ? 'light' : 'dark'
    localStorage.setItem(THEME_KEY, next)
    setTheme(next)
  }
  const logout = () => {
    setToken(null)
    setSignedIn(false)
    go('/')
  }

  if (route === '/app' || route.startsWith('/app/')) {
    if (!signedIn) return <Login onLoggedIn={() => setSignedIn(true)} />
    return <AppShell theme={theme} toggleTheme={toggleTheme} onLogout={logout} />
  }
  if (route === '/login') {
    return (
      <Login
        onLoggedIn={() => {
          setSignedIn(true)
          go('/app')
        }}
      />
    )
  }
  if (route === '/register') {
    return (
      <Register
        onSignedIn={() => {
          setSignedIn(true)
          go('/app')
        }}
      />
    )
  }
  const pub = { theme, onToggleTheme: toggleTheme, signedIn }
  if (route === '/try') return <Try {...pub} />
  if (route === '/privacy') return <Privacy {...pub} />
  if (route === '/terms') return <Terms {...pub} />
  if (route === '/refunds') return <Refunds {...pub} />
  if (route === '/contact') return <Contact {...pub} />
  return <Landing theme={theme} onToggleTheme={toggleTheme} signedIn={signedIn} />
}
