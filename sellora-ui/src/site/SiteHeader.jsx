import { Brand } from '../components/Logo'
import { MoonIcon, SunIcon } from '../components/Icons'
import { NAV } from './content'
import { go } from './route'
import { startLabel, startTarget, useSignupMode } from './signup'

export default function SiteHeader({ theme, onToggleTheme, signedIn, onScroll }) {
  const { inviteOnly } = useSignupMode()
  return (
    <header className="site-header">
      <div className="site-header-inner">
        <button className="brand-btn ghost" onClick={() => go('/')} aria-label="Tamqor home">
          <Brand />
        </button>
        <nav className="site-nav" aria-label="Sections">
          {NAV.map((n) => (
            <button key={n.id} className="ghost" onClick={() => onScroll(n.id)}>
              {n.label}
            </button>
          ))}
        </nav>
        <div className="site-actions">
          <button className="ghost icon-only" onClick={onToggleTheme} title="Switch light or dark theme" aria-label="Switch light or dark theme">
            {theme === 'dark' ? <SunIcon /> : <MoonIcon />}
          </button>
          {signedIn ? (
            <button className="primary" onClick={() => go('/app')}>Open dashboard</button>
          ) : (
            <>
              <button onClick={() => go('/login')}>Log in</button>
              <button className="primary" onClick={() => go(startTarget(inviteOnly))}>{startLabel(inviteOnly, 'Register')}</button>
            </>
          )}
        </div>
      </div>
    </header>
  )
}
