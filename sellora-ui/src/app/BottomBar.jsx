import { HomeIcon, BellIcon, MoreIcon, RupeeIcon, SparkIcon, TrendIcon } from '../components/Icons'
import { canAccess, ROLES } from '../config/roles'
import { link, useQueryString } from '../site/route'
import { useBadges } from '../state/usePageData'

const { OWNER, ACCOUNTANT, PACKER } = ROLES

/** Phone navigation (under 768px): Home, Sales, Finance, Alerts, Ask, and More for the full menu. */
export default function BottomBar({ path, role, onAlerts, onAsk, onMore }) {
  useQueryString()
  const { alerts } = useBadges()
  const tabs = [
    { id: 'home', label: 'Home', Icon: HomeIcon, to: '/app', roles: [OWNER], on: path === '/app' },
    { id: 'sales', label: 'Sales', Icon: TrendIcon, to: '/app/sales/overview', roles: [OWNER], on: path.startsWith('/app/sales') },
    { id: 'finance', label: 'Finance', Icon: RupeeIcon, to: '/app/finance/pnl', roles: [OWNER, ACCOUNTANT], on: path.startsWith('/app/finance') },
    { id: 'ops', label: 'Returns', Icon: TrendIcon, to: '/app/operations/returns', roles: [PACKER], on: path.startsWith('/app/operations') },
  ].filter((t) => canAccess(role, t.roles))
  return (
    <nav className="bottom-bar" aria-label="Quick menu">
      {tabs.map((t) => (
        <a key={t.id} className={t.on ? 'active' : ''} href={`#${link(t.to)}`}><t.Icon /><span>{t.label}</span></a>
      ))}
      {canAccess(role, [OWNER]) && (
        <>
          <button onClick={onAlerts}><span className="bb-icon"><BellIcon />{alerts > 0 && <i className="bell-count">{alerts > 99 ? '99+' : alerts}</i>}</span><span>Alerts</span></button>
          <button onClick={onAsk}><SparkIcon /><span>Ask</span></button>
        </>
      )}
      <button onClick={onMore}><MoreIcon /><span>More</span></button>
    </nav>
  )
}
