import { useEffect, useState } from 'react'
import { getProfile } from '../api'
import AskPanel from '../components/AskPanel'
import PlanBanner from '../components/billing/PlanBanner'
import SampleBanner from '../components/SampleBanner'
import ProductDrawer from '../components/ProductDrawer'
import { ToastProvider } from '../components/Toast'
import { rolesFor } from '../config/nav'
import { canAccess, roleOf } from '../config/roles'
import { link, useQueryString, useRoute } from '../site/route'
import BottomBar from './BottomBar'
import { normalise, ROUTES } from './routes'
import Sidebar from './Sidebar'
import Topbar from './Topbar'

// pages where the month and channel pickers mean nothing
const NO_FILTERS = new Set(['/app/operations/orders', '/app/operations/automations', '/app/operations/labels-setup', '/app/profile', '/app/settings', '/app/billing', '/app/admin/accounts'])

/** The signed-in app: menu, top bar, the page for the current address, and the panels that slide over it. */
export default function AppShell({ theme, toggleTheme, onLogout }) {
  const path = normalise(useRoute())
  const query = new URLSearchParams(useQueryString())
  const role = roleOf()
  // the menu and the alerts list belong to the page they were opened on, so they close when the page changes
  const [menuAt, setMenuAt] = useState(null)
  const [alertsAt, setAlertsAt] = useState(null)
  const menu = menuAt === path
  const alerts = alertsAt === path
  const setMenu = (open) => setMenuAt(open ? path : null)
  const setAlerts = (open) => setAlertsAt(open ? path : null)
  const [ask, setAsk] = useState(false)
  const [profile, setProfile] = useState(null)
  const [profileError, setProfileError] = useState('')

  useEffect(() => {
    let live = true
    getProfile().then((p) => live && setProfile(p)).catch((e) => live && setProfileError(e.message))
    return () => {
      live = false
    }
  }, [])

  const route = ROUTES[path]
  const allowed = canAccess(role, rolesFor(path))
  useEffect(() => {
    document.title = `${route ? route.title : 'Not found'} · Tamqor`
  }, [route])
  // a new page starts at the top
  useEffect(() => {
    window.scrollTo(0, 0)
  }, [path])

  const Page = route?.Page
  const product = query.get('product')

  return (
    <ToastProvider>
      <div className="shell">
        <div className={`scrim ${menu ? 'open' : ''}`} onClick={() => setMenu(false)} />
        <Sidebar path={path} role={role} profile={profile} open={menu} theme={theme} onTheme={toggleTheme} onLogout={onLogout} onAsk={() => { setAsk(true); setMenu(false) }} />
        <div className="content">
          <Topbar
            title={route?.title || 'Page not found'} subtitle={route?.subtitle} profile={profile} theme={theme} onTheme={toggleTheme}
            onLogout={onLogout} onMenu={() => setMenu(true)} onAsk={() => setAsk(true)} alertsOpen={alerts} onAlerts={() => setAlerts(!alerts)} showFilters={!NO_FILTERS.has(path)}
          />
          <SampleBanner />
          <PlanBanner />
          <main id="main-content">
            {!route ? (
              <div className="card"><p>There is no page at this address.</p><a className="btn primary" href={`#${link('/app')}`}>Back to the Command Center</a></div>
            ) : !allowed ? (
              <div className="alert warn">Your role cannot open this page.</div>
            ) : path === '/app/profile' && !profile ? (
              profileError ? <div className="alert error">{profileError}</div> : <p className="muted">Loading your profile…</p>
            ) : (
              <Page profile={profile} onProfile={setProfile} />
            )}
          </main>
        </div>
        <BottomBar path={path} role={role} onAlerts={() => setAlerts(!alerts)} onAsk={() => setAsk(true)} onMore={() => setMenu(true)} />
        {ask && <AskPanel onClose={() => setAsk(false)} />}
        {product && <ProductDrawer sku={product} />}
      </div>
    </ToastProvider>
  )
}
