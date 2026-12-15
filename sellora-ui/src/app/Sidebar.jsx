import { Avatar } from '../components/profile/ProfilePage'
import { LogoutIcon, MoonIcon, SunIcon } from '../components/Icons'
import { NAV_ICONS } from '../components/navIcons'
import { Brand } from '../components/Logo'
import { NAV, NAV_FOOT } from '../config/nav'
import { canAccess } from '../config/roles'
import { link, useQueryString } from '../site/route'
import { useBadges } from '../state/usePageData'

function Badge({ count }) {
  return count > 0 ? <span className="nav-badge" aria-label={`${count} to look at`}>{count > 99 ? '99+' : count}</span> : null
}

/** The left menu. Two levels: a group and its pages. Inventory is greyed with a lock. */
export default function Sidebar({ path, role, profile, open, theme, onTheme, onLogout, onAsk }) {
  useQueryString() // links keep month and channel, so they must be rebuilt when those change
  const badges = useBadges()
  const count = (name) => (name ? badges[name] || 0 : 0)
  const active = (p) => p === path

  const renderItem = (g) => {
    const Icon = NAV_ICONS[g.icon]
    if (g.children) {
      const kids = g.children
      const groupActive = kids.some((c) => active(c.path))
      return (
        <div key={g.id} className={`nav-group ${groupActive ? 'open' : ''}`}>
          <a className={`nav-item parent ${groupActive ? 'active' : ''}`} href={`#${link(kids[0].path)}`} title={g.label}>
            <Icon />
            <span>{g.label}</span>
            <Badge count={count(g.badge)} />
          </a>
          <div className="nav-children" hidden={!groupActive}>
            {kids.map((c) => (
              <a key={c.id} className={`nav-child ${active(c.path) ? 'active' : ''}`} href={`#${link(c.path)}`} aria-current={active(c.path) ? 'page' : undefined}>
                <span>{c.label}</span>
                <Badge count={count(c.badge)} />
              </a>
            ))}
          </div>
        </div>
      )
    }
    if (g.action) {
      return (
        <button key={g.id} className="nav-item" title={g.label} onClick={onAsk}>
          <Icon />
          <span>{g.label}</span>
        </button>
      )
    }
    return (
      <a key={g.id} className={`nav-item ${active(g.path) ? 'active' : ''} ${g.locked ? 'locked' : ''}`} href={`#${link(g.path)}`} title={g.locked ? `${g.label} (coming soon)` : g.label} aria-current={active(g.path) ? 'page' : undefined}>
        <Icon />
        <span>{g.label}</span>
        {g.locked && <em className="nav-soon">Soon</em>}
      </a>
    )
  }

  return (
    <aside className={`sidebar ${open ? 'open' : ''}`}>
      <Brand />
      <nav aria-label="Main menu">
        {NAV.filter((g) => canAccess(role, g.roles)).map(renderItem)}
        <hr className="nav-divider" />
        {NAV_FOOT.filter((g) => canAccess(role, g.roles)).map(renderItem)}
        {profile?.role === 'ADMIN' && renderItem({ id: 'admin-accounts', label: 'Accounts (staff)', icon: 'gear', path: '/app/admin/accounts' })}
      </nav>
      <div className="sidebar-foot">
        {profile && (
          <a className={`user-chip ${path === '/app/profile' ? 'active' : ''}`} href={`#${link('/app/profile')}`} title="My profile">
            <Avatar profile={profile} size={30} />
            <span className="user-text">
              <b>{profile.name || profile.email}</b>
              <small>{profile.businessName || 'My profile'}</small>
            </span>
          </a>
        )}
        <button title="Switch light or dark theme" onClick={onTheme}>
          {theme === 'dark' ? <SunIcon /> : <MoonIcon />}
          <span>{theme === 'dark' ? 'Light mode' : 'Dark mode'}</span>
        </button>
        <button title="Log out" onClick={onLogout}>
          <LogoutIcon />
          <span>Log out</span>
        </button>
      </div>
    </aside>
  )
}
