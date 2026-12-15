// Every page of the signed-in app. Who may open it is set in config/nav.js (rolesFor).
import Soon from '../components/Soon'
import CommandCenter from '../pages/CommandCenter'
import SkuMapping from '../pages/catalogue/SkuMapping'
import PnlPage from '../pages/finance/PnlPage'
import UploadPage from '../pages/UploadPage'
import ProfilePage from '../components/profile/ProfilePage'

// stands in for pages that are built in the next step
const later = (what) => () => <Soon what={what} />

export const ROUTES = {
  '/app': { title: 'Command Center', subtitle: 'How the business is doing, and what needs you today', Page: CommandCenter },
  '/app/sales/overview': { title: 'Sales overview', subtitle: 'Units, revenue and how they split by channel', Page: later('Sales overview') },
  '/app/sales/channel': { title: 'Sales by channel', subtitle: 'Flipkart and Meesho side by side', Page: later('Sales by channel') },
  '/app/sales/product': { title: 'Sales by product', subtitle: 'Every product, best profit first', Page: later('Sales by product') },
  '/app/marketing/ads': { title: 'Ads overview', subtitle: 'What ads cost against what you sold', Page: later('Ads overview') },
  '/app/marketing/check': { title: 'Listings ads check', subtitle: 'Listings where the ads cost more than the listing earns', Page: later('Listings ads check') },
  '/app/operations/returns': { title: 'Returns & RTO', subtitle: 'What comes back, and which listings it comes back from', Page: later('Returns and RTO') },
  '/app/inventory': { title: 'Inventory', subtitle: 'Coming soon', Page: later('Inventory') },
  '/app/finance/pnl': { title: 'Profit & loss', subtitle: 'From sales to what is really left', Page: PnlPage },
  '/app/finance/expenses': { title: 'Expenses', subtitle: 'Fixed monthly costs and costs per unit', Page: later('Expenses') },
  '/app/finance/gst': { title: 'GST reports', subtitle: 'Monthly GST report email', Page: later('GST reports') },
  '/app/catalogue/products': { title: 'Products & costs', subtitle: 'What each product costs you', Page: later('Products and costs') },
  '/app/catalogue/mapping': { title: 'SKU mapping', subtitle: 'Which of your products each marketplace listing sells', Page: SkuMapping },
  '/app/upload': { title: 'Upload reports', subtitle: 'The monthly Flipkart and Meesho reports', Page: UploadPage },
  '/app/settings': { title: 'Settings', subtitle: 'Status thresholds and display', Page: later('Settings') },
  '/app/profile': { title: 'My profile', subtitle: 'Your account and business details', Page: ProfilePage },
}

/** '/app/' and '/app' are the same page. */
export const normalise = (p) => (p.length > 4 && p.endsWith('/') ? p.slice(0, -1) : p)
