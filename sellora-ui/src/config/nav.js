import { ROLES } from './roles'

const { OWNER, ACCOUNTANT, PACKER } = ROLES

// The sidebar, two levels at most. `icon` is a name from components/Icons. `badge` names a count worked out in app/badges.
// Every path here is also a route in app/routes.jsx, and `roles` decides who can open it.
export const NAV = [
  { id: 'command', label: 'Command Center', icon: 'home', path: '/app', roles: [OWNER] },
  {
    id: 'sales', label: 'Sales', icon: 'trend', roles: [OWNER],
    children: [
      { id: 'sales-overview', label: 'Overview', path: '/app/sales/overview' },
      { id: 'sales-channel', label: 'By channel', path: '/app/sales/channel' },
      { id: 'sales-product', label: 'By product', path: '/app/sales/product' },
    ],
  },
  {
    id: 'marketing', label: 'Marketing', icon: 'megaphone', roles: [OWNER], badge: 'ads',
    children: [
      { id: 'ads-overview', label: 'Ads overview', path: '/app/marketing/ads' },
      { id: 'ads-check', label: 'Listings ads check', path: '/app/marketing/check', badge: 'ads' },
    ],
  },
  {
    id: 'operations', label: 'Operations', icon: 'truck', roles: [OWNER, PACKER],
    children: [
      { id: 'automations', label: 'Automations', path: '/app/operations/automations' },
      { id: 'orders-labels', label: 'Dispatch & labels', path: '/app/operations/orders' },
      { id: 'returns', label: 'Returns & RTO', path: '/app/operations/returns' },
    ],
  },
  { id: 'inventory', label: 'Inventory', icon: 'lock', path: '/app/inventory', roles: [OWNER], locked: true },
  {
    id: 'finance', label: 'Finance', icon: 'rupee', roles: [OWNER, ACCOUNTANT],
    children: [
      { id: 'pnl', label: 'P&L', path: '/app/finance/pnl' },
      { id: 'expenses', label: 'Expenses', path: '/app/finance/expenses' },
      { id: 'gst', label: 'GST reports', path: '/app/finance/gst' },
    ],
  },
  {
    id: 'catalogue', label: 'Catalogue', icon: 'box', roles: [OWNER], badge: 'unmapped',
    children: [
      { id: 'products', label: 'Products & costs', path: '/app/catalogue/products' },
      { id: 'mapping', label: 'SKU mapping', path: '/app/catalogue/mapping', badge: 'unmapped' },
    ],
  },
]

// Below the divider.
export const NAV_FOOT = [
  { id: 'upload', label: 'Upload reports', icon: 'upload', path: '/app/upload', roles: [OWNER, ACCOUNTANT] },
  { id: 'ask', label: 'Ask Tamqor', icon: 'spark', action: 'ask', roles: [OWNER] },
  { id: 'billing', label: 'Plan & billing', icon: 'rupee', path: '/app/billing', roles: [OWNER] },
  { id: 'settings', label: 'Settings', icon: 'gear', path: '/app/settings', roles: [OWNER] },
]

/** Every nav entry that has a path, with the roles it inherits from its group. */
export function flatRoutes() {
  const out = []
  for (const g of [...NAV, ...NAV_FOOT]) {
    if (g.path) out.push({ path: g.path, label: g.label, group: g.label, roles: g.roles })
    for (const c of g.children || []) out.push({ path: c.path, label: c.label, group: g.label, roles: g.roles })
  }
  return out
}

/** Roles allowed on a path. The profile page and the not-found page are open to everyone. */
export function rolesFor(path) {
  return flatRoutes().find((r) => r.path === path)?.roles
}
