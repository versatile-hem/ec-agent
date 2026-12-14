// All marketing copy lives here. Edit this file to change the landing page.
// NOTE: prices below are placeholders. Set the real ones before publishing.

export const NAV = [
  { id: 'features', label: 'Features' },
  { id: 'how', label: 'How it works' },
  { id: 'pricing', label: 'Pricing' },
  { id: 'faq', label: 'FAQ' },
]

export const FEATURES = [
  { title: 'Profit you can trust', status: 'Live', text: 'Upload your Flipkart and Meesho reports and see profit after fees, returns, ads, GST and product cost, per listing and per product.' },
  { title: 'Products and listings', status: 'Live', text: 'Map every marketplace listing to one product with its own cost, packing and GST rate. See all listings of a product in one place.' },
  { title: 'Order and label automation', status: 'Live', text: 'Flipkart labels and packing, batch printing, dispatch and Meesho order accepting run on a schedule, with alerts when something fails.' },
  { title: 'Monthly GST report', status: 'Live', text: 'The last month’s Flipkart GST report is mailed to you and your accountant on the 11th, ready for filing.' },
  { title: 'Inventory', status: 'Coming soon', text: 'Stock across channels in one view, with low-stock alerts.' },
  { title: 'AI insights', status: 'Coming soon', text: 'Plain-language answers such as which ads to pause and what price breaks even, based on your own numbers.' },
]

export const STEPS = [
  { n: '1', title: 'Upload your reports', text: 'Drop in the marketplace reports you already download each month.' },
  { n: '2', title: 'Add what each product costs', text: 'Purchase price, packing and GST once. Tamqor reuses it every month.' },
  { n: '3', title: 'See what you really earned', text: 'Profit per listing and per product, with a list of anything that still needs attention.' },
]

export const PLANS = [
  {
    id: 'starter', name: 'Starter', price: 'Free', per: '', blurb: 'For sellers getting started on one channel.',
    items: ['1 marketplace', 'Monthly P&L report', 'Up to 25 products', 'Excel download'],
    cta: 'Start free',
  },
  {
    id: 'growth', name: 'Growth', price: '₹999', per: '/ month', blurb: 'For sellers on several channels.', featured: true,
    items: ['Flipkart and Meesho', 'Unlimited products and listings', 'Order and label automation', 'Monthly GST report mail', 'Email support'],
    cta: 'Choose Growth',
  },
  {
    id: 'scale', name: 'Scale', price: 'Talk to us', per: '', blurb: 'For teams and larger catalogues.',
    items: ['Everything in Growth', 'More channels as they launch', 'Multiple users', 'Priority support'],
    cta: 'Contact us',
  },
]

export const FAQ = [
  { q: 'Which marketplaces does Tamqor support?', a: 'Flipkart and Meesho today. Amazon is planned.' },
  { q: 'Where does my data come from?', a: 'From the reports you upload, such as the Flipkart P&L, the Flipkart ads report and the Meesho catalog summary. Tamqor does not need your marketplace password.' },
  { q: 'Can I claim the GST I pay on purchases?', a: 'That depends on your GST registration and your invoices, so please ask your accountant. Tamqor lets you enter your cost before GST, so the profit reflects the input credit you claim.' },
  { q: 'Is the profit figure exact?', a: 'It is as exact as the reports and the costs you enter. Listings without a cost are flagged so you know which numbers are incomplete.' },
  { q: 'Why is the name Tamqor?', a: 'It comes from “tamkarum”, the Babylonian word for a merchant who kept honest ledgers.' },
]
