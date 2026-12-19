// Every page of the signed-in app. Who may open it is set in config/nav.js (rolesFor).
import CommandCenter from '../pages/CommandCenter'
import ProductsCosts from '../pages/catalogue/ProductsCosts'
import SkuMapping from '../pages/catalogue/SkuMapping'
import Expenses from '../pages/finance/Expenses'
import Gst from '../pages/finance/Gst'
import Inventory from '../pages/inventory/Inventory'
import { AdsCheck, AdsOverview } from '../pages/marketing/Marketing'
import Automations from '../pages/operations/Automations'
import LabelSetup from '../pages/operations/LabelSetup'
import OrdersLabels from '../pages/operations/OrdersLabels'
import Returns from '../pages/operations/Returns'
import { SalesByChannel, SalesByProduct, SalesOverview } from '../pages/sales/Sales'
import Settings from '../pages/Settings'
import PnlPage from '../pages/finance/PnlPage'
import UploadPage from '../pages/UploadPage'
import ProfilePage from '../components/profile/ProfilePage'
import AdminAccounts from '../pages/AdminAccounts'
import Billing from '../pages/Billing'

export const ROUTES = {
  '/app': { title: 'Command Center', subtitle: 'How the business is doing, and what needs you today', Page: CommandCenter },
  '/app/sales/overview': { title: 'Sales overview', subtitle: 'Units, revenue and how they split by channel', Page: SalesOverview },
  '/app/sales/channel': { title: 'Sales by channel', subtitle: 'Flipkart and Meesho side by side', Page: SalesByChannel },
  '/app/sales/product': { title: 'Sales by product', subtitle: 'Every product, best profit first', Page: SalesByProduct },
  '/app/marketing/ads': { title: 'Ads overview', subtitle: 'What ads cost against what you sold', Page: AdsOverview },
  '/app/marketing/check': { title: 'Listings ads check', subtitle: 'Listings where the ads cost more than the listing earns', Page: AdsCheck },
  '/app/operations/automations': { title: 'Automations', subtitle: 'Jobs Tamqor can run for you', Page: Automations },
  '/app/operations/orders': { title: 'Dispatch & labels', subtitle: 'New orders, their labels, and what needs you', Page: OrdersLabels },
  '/app/operations/labels-setup': { title: 'Set up Flipkart auto-labels', subtitle: 'Four short steps. You can stop and continue later', Page: LabelSetup },
  '/app/operations/returns': { title: 'Returns & RTO', subtitle: 'What comes back, and which listings it comes back from', Page: Returns },
  '/app/inventory': { title: 'Inventory', subtitle: 'Coming soon', Page: Inventory },
  '/app/finance/pnl': { title: 'Profit & loss', subtitle: 'From sales to what is really left', Page: PnlPage },
  '/app/finance/expenses': { title: 'Expenses', subtitle: 'Fixed monthly costs and costs per unit', Page: Expenses },
  '/app/finance/gst': { title: 'GST reports', subtitle: 'Monthly GST report email', Page: Gst },
  '/app/catalogue/products': { title: 'Products & costs', subtitle: 'What each product costs you', Page: ProductsCosts },
  '/app/catalogue/mapping': { title: 'SKU mapping', subtitle: 'Which of your products each marketplace listing sells', Page: SkuMapping },
  '/app/upload': { title: 'Upload reports', subtitle: 'The monthly Flipkart and Meesho reports', Page: UploadPage },
  '/app/settings': { title: 'Settings', subtitle: 'Status thresholds and display', Page: Settings },
  '/app/billing': { title: 'Plan & billing', subtitle: 'Your plan, what it costs and how to switch it on', Page: Billing },
  '/app/admin/accounts': { title: 'Accounts', subtitle: 'Staff only: sellers, plans and requests', Page: AdminAccounts },
  '/app/profile': { title: 'My profile', subtitle: 'Your account and business details', Page: ProfilePage },
}

/** '/app/' and '/app' are the same page. */
export const normalise = (p) => (p.length > 4 && p.endsWith('/') ? p.slice(0, -1) : p)
