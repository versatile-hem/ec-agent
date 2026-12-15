import { useEffect, useMemo, useRef, useState } from 'react'
import { Avatar } from '../components/profile/ProfilePage'
import { BellIcon, MenuIcon, MoonIcon, RupeeIcon, SearchIcon, SparkIcon, SunIcon, LogoutIcon, UserIcon } from '../components/Icons'
import MonthPicker from '../components/MonthPicker'
import { itemLink } from '../lib/links'
import { go, link, setQuery } from '../site/route'
import { CHANNELS, useSelection } from '../state/selection'
import { useBadges, usePageData } from '../state/usePageData'
import { Channel } from '../components/Badges'

function useDismiss(ref, open, close) {
  useEffect(() => {
    if (!open) return
    const onDown = (e) => !ref.current?.contains(e.target) && close()
    const onKey = (e) => e.key === 'Escape' && close()
    document.addEventListener('mousedown', onDown)
    document.addEventListener('keydown', onKey)
    return () => {
      document.removeEventListener('mousedown', onDown)
      document.removeEventListener('keydown', onKey)
    }
  }, [open, close, ref])
}

/** Finds products (by SKU or name) and channel listings (by channel SKU or title) in the selected month. */
function SearchBox() {
  const { full } = usePageData()
  const [q, setQ] = useState('')
  const [open, setOpen] = useState(false)
  const box = useRef(null)
  const close = () => setOpen(false)
  useDismiss(box, open, close)

  const found = useMemo(() => {
    const needle = q.trim().toLowerCase()
    if (!needle || !full) return { products: [], listings: [] }
    const has = (...vals) => vals.some((v) => (v || '').toLowerCase().includes(needle))
    return {
      products: (full.products || []).filter((p) => has(p.itemSku, p.itemName)).slice(0, 5),
      listings: (full.listings || []).filter((l) => has(l.channelSku, l.title)).slice(0, 6),
    }
  }, [q, full])
  const nothing = q.trim() && !found.products.length && !found.listings.length

  const pick = (fn) => {
    fn()
    setQ('')
    close()
  }
  const first = () => {
    if (found.products[0]) pick(() => setQuery({ product: found.products[0].itemSku }))
    else if (found.listings[0]) pick(() => go('/app/finance/pnl', { q: found.listings[0].channelSku }))
  }

  return (
    <div className="search" ref={box}>
      <label className="searchbox">
        <SearchIcon />
        <input
          type="search" value={q} placeholder="Search SKU or product" aria-label="Search product SKU or channel SKU"
          onChange={(e) => { setQ(e.target.value); setOpen(true) }}
          onFocus={() => setOpen(true)}
          onKeyDown={(e) => e.key === 'Enter' && first()}
        />
      </label>
      {open && q.trim() && (
        <div className="popover search-results" role="listbox">
          {found.products.length > 0 && <p className="pop-title">Products</p>}
          {found.products.map((p) => (
            <button key={p.itemSku} className="pop-row" onClick={() => pick(() => setQuery({ product: p.itemSku }))}>
              <b>{p.itemSku}</b>
              <small className="muted">{p.itemName}</small>
            </button>
          ))}
          {found.listings.length > 0 && <p className="pop-title">Channel listings</p>}
          {found.listings.map((l) => (
            <button key={`${l.channel}|${l.channelSku}`} className="pop-row" onClick={() => pick(() => go('/app/finance/pnl', { q: l.channelSku }))}>
              <span><Channel channel={l.channel} /> <b>{l.channelSku}</b></span>
              <small className="muted">{l.title}</small>
            </button>
          ))}
          {nothing && <p className="muted small pop-empty">No product or listing matches “{q}”. {full ? '' : 'The report is still loading.'}</p>}
        </div>
      )}
    </div>
  )
}

/** The needs-action list, opened from the bell (desktop) or the Alerts tab (phone). */
export function AlertsPanel({ onClose }) {
  const { items } = useBadges()
  const ref = useRef(null)
  useDismiss(ref, true, onClose)
  return (
    <div className="popover alerts-pop" ref={ref} role="dialog" aria-label="Needs action">
      <p className="pop-title">Needs action ({items.length})</p>
      {items.length === 0 && <p className="muted small pop-empty">Nothing needs action this month.</p>}
      {items.slice(0, 8).map((it) => (
        <a key={it.key} className="pop-row" href={`#${itemLink(it)}`} onClick={onClose}>
          <span><Channel channel={it.channel} /> <b>{it.channelSku}</b></span>
          <small className="muted">{it.reasons[0]}</small>
        </a>
      ))}
      <a className="pop-foot" href={`#${link('/app')}`} onClick={onClose}>See everything on the Command Center</a>
    </div>
  )
}

function UserMenu({ profile, theme, onTheme, onLogout }) {
  const [open, setOpen] = useState(false)
  const ref = useRef(null)
  const close = () => setOpen(false)
  useDismiss(ref, open, close)
  return (
    <div className="usermenu" ref={ref}>
      <button className="ghost avatar-btn" aria-label="Account menu" aria-expanded={open} onClick={() => setOpen((o) => !o)}>
        {profile ? <Avatar profile={profile} size={32} /> : <UserIcon />}
      </button>
      {open && (
        <div className="popover user-pop" role="menu">
          <p className="pop-title">{profile?.name || profile?.email || 'Account'}</p>
          <a className="pop-row" role="menuitem" href={`#${link('/app/profile')}`} onClick={close}><span><UserIcon /> My profile</span></a>
          <a className="pop-row" role="menuitem" href={`#${link('/app/billing')}`} onClick={close}><span><RupeeIcon /> Plan &amp; billing</span></a>
          <button className="pop-row" role="menuitem" onClick={() => { onTheme(); close() }}>
            <span>{theme === 'dark' ? <SunIcon /> : <MoonIcon />} {theme === 'dark' ? 'Light mode' : 'Dark mode'}</span>
          </button>
          <button className="pop-row" role="menuitem" onClick={onLogout}><span><LogoutIcon /> Log out</span></button>
        </div>
      )}
    </div>
  )
}

/** Title on the left. On the right: search, month and compare, channel, alerts, Ask and the account menu. */
export default function Topbar({ title, subtitle, profile, theme, onTheme, onLogout, onMenu, onAsk, alertsOpen, onAlerts, showFilters = true }) {
  const sel = useSelection()
  const { alerts } = useBadges()
  return (
    <header className="topbar">
      <div className="topbar-row">
        <div className="topbar-left">
          <button className="menu-btn ghost" aria-label="Open menu" onClick={onMenu}><MenuIcon /></button>
          <div className="titles">
            <h1>{title}</h1>
            {subtitle && <p className="muted">{subtitle}</p>}
          </div>
        </div>
        <div className="topbar-tools">
          <SearchBox />
          <div className="bell-wrap">
            <button className="ghost bell" aria-label={`Alerts, ${alerts} need action`} aria-expanded={alertsOpen} onClick={onAlerts}>
              <BellIcon />
              {alerts > 0 && <span className="bell-count">{alerts > 99 ? '99+' : alerts}</span>}
            </button>
            {alertsOpen && <AlertsPanel onClose={onAlerts} />}
          </div>
          <button className="ask-btn" onClick={onAsk}><SparkIcon /> <span className="ask-text">Ask</span></button>
          <UserMenu profile={profile} theme={theme} onTheme={onTheme} onLogout={onLogout} />
        </div>
      </div>
      {showFilters && (
      <div className="filter-bar">
        <div className="month" role="group" aria-label="Month">
          <MonthPicker value={sel.month} onChange={sel.setMonth} />
          <label className="check compare" title="Show the change since the month before">
            <input type="checkbox" checked={sel.compare} onChange={(e) => sel.setCompare(e.target.checked)} />
            <span>vs previous month</span>
          </label>
        </div>
        <label className="channel-select">
          <span className="sr-only">Channel</span>
          <select value={sel.channel} onChange={(e) => sel.setChannel(e.target.value)} aria-label="Channel">
            {CHANNELS.map((c) => <option key={c} value={c}>{c === 'ALL' ? 'All channels' : c === 'FLIPKART' ? 'Flipkart' : 'Meesho'}</option>)}
          </select>
        </label>
      </div>
      )}
    </header>
  )
}
