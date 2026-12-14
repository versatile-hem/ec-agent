import { useEffect, useState } from 'react'
import { previousMonth } from './format'
import { getProfile } from './api'
import { BoxIcon, ChartIcon, LogoutIcon, MenuIcon, MoonIcon, SunIcon, UserIcon } from './components/Icons'
import { Brand } from './components/Logo'
import MonthPicker from './components/MonthPicker'
import PnlPage from './components/pnl/PnlPage'
import ProductsPage from './components/products/ProductsPage'
import ProfilePage, { Avatar } from './components/profile/ProfilePage'

// Add a feature by adding an entry here and a page component for it.
const MODULES = [
  { id: 'pnl', label: 'P&L', title: 'Profit & loss', subtitle: 'Upload the monthly reports and see what you really earned', icon: ChartIcon, page: PnlPage },
  { id: 'products', label: 'Products', title: 'Products & listings', subtitle: 'Every product, the listings on each channel and how they sold', icon: BoxIcon, page: ProductsPage },
  { id: 'profile', label: 'My profile', title: 'My profile', subtitle: 'Your account and business details', icon: UserIcon, page: ProfilePage, noMonth: true, hidden: true },
]

export default function App({ theme, toggleTheme, onLogout }) {
  const [moduleId, setModuleId] = useState(MODULES[0].id)
  const [month, setMonth] = useState(() => localStorage.getItem('pnl_month') || previousMonth())
  const [refreshKey, setRefreshKey] = useState(0)

  const [drawer, setDrawer] = useState(false)
  const [profile, setProfile] = useState(null)
  const [profileError, setProfileError] = useState('')

  useEffect(() => {
    let live = true
    getProfile().then((p) => live && setProfile(p)).catch((e) => live && setProfileError(e.message))
    return () => {
      live = false
    }
  }, [])

  useEffect(() => localStorage.setItem('pnl_month', month), [month])

  const mod = MODULES.find((m) => m.id === moduleId)
  const Page = mod.page

  return (
    <div className="shell">
      <div className={`scrim ${drawer ? 'open' : ''}`} onClick={() => setDrawer(false)} />
      <aside className={`sidebar ${drawer ? 'open' : ''}`}>
        <Brand />
        <nav>
          {MODULES.filter((m) => !m.hidden).map((m) => (
            <button
              key={m.id}
              className={moduleId === m.id ? 'active' : ''}
              title={m.label}
              onClick={() => {
                setModuleId(m.id)
                setDrawer(false)
              }}
            >
              <m.icon />
              <span>{m.label}</span>
            </button>
          ))}
        </nav>
        <div className="sidebar-foot">
          {profile && (
            <button
              className={`user-chip ${moduleId === 'profile' ? 'active' : ''}`}
              title="My profile"
              onClick={() => {
                setModuleId('profile')
                setDrawer(false)
              }}
            >
              <Avatar profile={profile} size={30} />
              <span className="user-text">
                <b>{profile.name || profile.email}</b>
                <small>{profile.businessName || 'My profile'}</small>
              </span>
            </button>
          )}
          <button title="Switch light or dark theme" onClick={toggleTheme}>
            {theme === 'dark' ? <SunIcon /> : <MoonIcon />}
            <span>{theme === 'dark' ? 'Light mode' : 'Dark mode'}</span>
          </button>
          <button
            title="Log out"
            onClick={onLogout}
          >
            <LogoutIcon />
            <span>Log out</span>
          </button>
        </div>
      </aside>

      <div className="content">
        <header className="topbar">
          <div className="topbar-left">
            <button className="menu-btn ghost" aria-label="Open menu" onClick={() => setDrawer(true)}>
              <MenuIcon />
            </button>
            <div>
              <h1>{mod.title}</h1>
              <p className="muted">{mod.subtitle}</p>
            </div>
          </div>
          {!mod.noMonth && (
            <div className="month">
              <span>Month</span>
              <MonthPicker value={month} onChange={setMonth} />
            </div>
          )}
        </header>
        <main>
          {mod.id === 'profile' && !profile ? (
            profileError ? <div className="alert error">{profileError}</div> : <p className="muted">Loading your profile…</p>
          ) : (
            <Page
              month={month}
              onMonthChange={setMonth}
              refreshKey={refreshKey}
              onChanged={() => setRefreshKey((k) => k + 1)}
              profile={profile}
              onProfile={setProfile}
            />
          )}
        </main>
      </div>
    </div>
  )
}
