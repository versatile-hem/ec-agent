// Who is behind Tamqor. Fill this in before launch: the legal pages, the contact page and the footer all read it.
// Sellers (and payment gateways such as Razorpay) expect a real company name, address and a way to reach you.
// Anything left empty is simply not shown.
export const COMPANY = {
  name: '', // registered company name, for example "Example Traders Private Limited"
  address: '', // full registered address, one line is fine
  gstin: '', // optional, shown in the footer of the Terms
  email: 'connect@tamqor.com', // support email
  whatsapp: '', // digits only with country code, for example 919876543210
  phone: '', // optional landing number, shown as written
  hours: 'Monday to Saturday, 10 am to 6 pm IST',
  city: '', // for "courts of <city>" in the Terms
}

export const PRODUCT = 'Tamqor'
export const LAST_UPDATED = '18 December 2026'

export const whatsappLink = (text = 'Hello, I would like to know more about Tamqor.') =>
  COMPANY.whatsapp ? `https://wa.me/${COMPANY.whatsapp.replace(/\D/g, '')}?text=${encodeURIComponent(text)}` : ''

export const hasContact = () => !!(COMPANY.email || COMPANY.whatsapp || COMPANY.phone)
