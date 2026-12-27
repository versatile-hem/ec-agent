// All marketing copy lives here. Edit this file to change the landing page.

export const NAV = [
  { id: 'features', label: 'Features' },
  { id: 'how', label: 'How it works' },
  { id: 'automation', label: 'Orders & labels' },
  { id: 'pricing', label: 'Pricing' },
  { id: 'faq', label: 'FAQ' },
]

export const YOUTUBE_CHANNEL = 'https://www.youtube.com/@Tamqor'
export const HOW_TO_VIDEO_ID = 'vJdqwWCXyqo'

export const FEATURES = [
  { title: 'Profit you can trust', status: 'Live', text: 'Upload your Flipkart and Meesho reports and see profit after fees, returns, ads, GST and product cost, per listing and per product.' },
  { title: 'Products and listings', status: 'Live', text: 'Map every marketplace listing to one product with its own cost, packing and GST rate. See all listings of a product in one place.' },
  { title: 'Order and label automation', status: 'Early access', text: 'Flipkart labels, packing and batch printing, dispatch, and Meesho order accepting run on a schedule at your packing desk. We set it up with you.' },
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
    id: 'free', name: 'Free', price: 'Free', per: 'forever', blurb: 'The profit calculator. See what you really earn on Flipkart and Meesho.',
    items: ['Profit by listing and by product', 'Ads check: where ads cost more than they earn', 'Costs, GST and expenses worked into every figure', 'Month and financial-year trends', 'Excel download of every report', 'No card needed'],
    cta: 'Start free', to: '/register',
  },
  {
    id: 'pro', name: 'Pro', price: '₹1,999', per: '/ month + GST', blurb: 'Adds order and label automation.', featured: true,
    items: ['Everything in Free', 'Orders picked up, Meesho orders accepted for you', 'Flipkart and Meesho labels made and printed in batches', 'Dispatch marked, with an alert if anything fails', '15 days free to try, no card needed'],
    cta: 'Try Pro free for 15 days', to: '/register',
  },
  {
    id: 'enterprise', name: 'Enterprise', price: 'Let’s talk', per: '', blurb: 'For larger catalogues and teams.',
    items: ['Everything in Pro', 'Help setting up your catalogue and costs', 'Priority support', 'Other needs, such as more channels or team access, as we agree'],
    cta: 'Talk to us', to: '/register', note: 'Create an account, then choose Talk to us on the Plan & billing page.',
  },
]

export const AUTOMATION = {
  title: 'Orders and labels, handled while you pack',
  lead: 'The slowest part of a seller’s day is not selling, it is getting each order accepted, labelled and out of the door. Tamqor’s automation does that on a schedule.',
  status: 'Early access',
  steps: [
    { title: 'Orders come in', text: 'New Flipkart and Meesho orders are picked up every few minutes. Meesho orders are accepted for you.' },
    { title: 'Labels are made and printed', text: 'Flipkart packing and labels are created, then printed together in a batch on your label printer.' },
    { title: 'Dispatch is marked', text: 'Shipments are marked ready to dispatch, and you get an alert if anything fails so nothing is silently missed.' },
  ],
  note: 'It runs on a computer at your packing desk, next to your label printer, so we set it up with you rather than switch it on from here. It is in early access: we are adding sellers one by one.',
  cta: 'Ask us to set it up',
}

export const FAQ = [
  { q: 'Is the profit calculator really free?', a: 'Yes, forever. Upload your reports, set your costs, map your listings and download everything with no payment and no time limit. Only order and label automation is paid.' },
  { q: 'What happens after the 15 day trial?', a: 'The trial is for order and label automation. When it ends, that part pauses until you choose Pro. The profit calculator keeps working and nothing is deleted.' },
  { q: 'Do I need a card to start?', a: 'No. You sign up with Google and nothing is charged. Pro is only switched on when you ask for it.' },
  { q: 'How do I pay for Pro?', a: 'Pro is ₹1,999 a month plus 18% GST. Online payment is being set up. Until then, ask for Pro on the Plan & billing page and we will call you, take the payment by UPI or bank transfer and switch it on the same day.' },
  { q: 'Is order and label automation switched on for me automatically?', a: 'No. It runs on a computer at your packing desk with your label printer, so we install and connect it with you. Ask for it on the Orders & labels page in the app, or contact us.' },
  { q: 'Which marketplaces does Tamqor support?', a: 'Flipkart and Meesho today. Amazon is planned.' },
  { q: 'Where does my data come from?', a: 'From the reports you upload, such as the Flipkart P&L, the Flipkart ads report and the Meesho catalog summary. Tamqor does not need your marketplace password.' },
  { q: 'Can I claim the GST I pay on purchases?', a: 'That depends on your GST registration and your invoices, so please ask your accountant. Tamqor lets you enter your cost before GST, so the profit reflects the input credit you claim.' },
  { q: 'Is the profit figure exact?', a: 'It is as exact as the reports and the costs you enter. Listings without a cost are flagged so you know which numbers are incomplete.' },
  { q: 'Why is the name Tamqor?', a: 'It comes from “tamkarum”, the Babylonian word for a merchant who kept honest ledgers.' },
]
