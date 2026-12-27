// Privacy Policy, Terms of Service, Refund Policy and Contact. The wording is a plain-language starting point and
// should be read by a lawyer before launch; the facts it states (what is stored, price, trial) match how Tamqor works.
import { useEffect } from 'react'
import SiteFooter from './SiteFooter'
import SiteHeader from './SiteHeader'
import { COMPANY, hasContact, LAST_UPDATED, PRODUCT, whatsappLink } from './company'
import { YOUTUBE_CHANNEL } from './content'
import { go } from './route'

const who = () => COMPANY.name || PRODUCT
const mail = () => (COMPANY.email ? <a href={`mailto:${COMPANY.email}`}>{COMPANY.email}</a> : 'the contact details on our Contact page')

function Page({ title, updated = true, children, theme, onToggleTheme, signedIn }) {
  useEffect(() => {
    document.title = `${title} · ${PRODUCT}`
    window.scrollTo(0, 0)
  }, [title])
  const toHome = (id) => {
    go('/')
    setTimeout(() => document.getElementById(id)?.scrollIntoView({ behavior: 'smooth', block: 'start' }), 60)
  }
  return (
    <div className="site">
      <SiteHeader theme={theme} onToggleTheme={onToggleTheme} signedIn={signedIn} onScroll={toHome} />
      <main className="legal">
        <h1>{title}</h1>
        {updated && <p className="muted small">Last updated {LAST_UPDATED}</p>}
        {children}
      </main>
      <SiteFooter />
    </div>
  )
}

export function Privacy(props) {
  return (
    <Page title="Privacy Policy" {...props}>
      <p>This policy explains what {who()} (“we”) collects when you use {PRODUCT}, why, and what you can ask us to do about it. {PRODUCT} is an operations and profit tool for online sellers.</p>
      <h2>What we collect</h2>
      <ul>
        <li><b>Your Google account details</b> when you sign in with Google: your name, email address and profile picture. We never see your Google password.</li>
        <li><b>What you tell us</b>: your business name, GSTIN and phone number if you add them to your profile, and any message you send us.</li>
        <li><b>The business data you upload</b>: marketplace reports such as the Flipkart P&amp;L, Flipkart ads report and Meesho catalog summary, plus the product costs, listing mappings and expenses you enter.</li>
        <li><b>Basic usage records</b>: when you sign in, and technical logs our servers keep to run and secure the service.</li>
      </ul>
      <p>We do not ask for, and you should not give us, your marketplace passwords, bank card numbers or banking passwords.</p>
      <h2>How we use it</h2>
      <ul>
        <li>To work out your profit and show you reports, charts and alerts.</li>
        <li>To run your account: your plan, billing and support.</li>
        <li>To keep {PRODUCT} secure and to fix problems.</li>
      </ul>
      <p>We do not sell your data. We do not use your uploaded business data to advertise to you or to anyone else, and we do not show one seller’s data to another.</p>
      <h2>Who else handles it</h2>
      <p>We use trusted providers to run the service: Amazon Web Services for hosting (our servers are in India, Mumbai region) and Google for sign-in. They process data only to provide those services. We may also share information when the law requires it.</p>
      <h2>How long we keep it</h2>
      <p>We keep your data while your account is open. If a trial or plan ends, your data stays and you can still view, change and download it in the profit calculator. You can ask us to delete your account and data at any time; we will do so within 30 days, except for records we must keep by law (such as invoices).</p>
      <h2>Your choices</h2>
      <p>You can see and edit your profile in the app. You can ask us for a copy of your data, to correct it, or to delete it, by writing to {mail()}. We will reply within a reasonable time.</p>
      <h2>Security</h2>
      <p>Your data is kept in a separate account from every other seller’s, sent over an encrypted connection, and backed up regularly. No system is perfectly secure, so please use a strong password for any staff login and tell us at once if you suspect a problem.</p>
      <h2>Children</h2>
      <p>{PRODUCT} is for businesses and is not meant for anyone under 18.</p>
      <h2>Changes and contact</h2>
      <p>If we change this policy in a way that matters, we will tell you in the app or by email. Questions: {mail()}.{COMPANY.address ? ` ${who()}, ${COMPANY.address}.` : ''}</p>
    </Page>
  )
}

export function Terms(props) {
  return (
    <Page title="Terms of Service" {...props}>
      <p>These terms are the agreement between you and {who()} (“we”) for using {PRODUCT}. By creating an account or using the service you accept them.</p>
      <h2>The service</h2>
      <p>{PRODUCT} turns the marketplace reports and costs you give it into profit figures, charts and alerts. It also offers order and label automation, which we set up for you on request.</p>
      <h2>Your account</h2>
      <ul>
        <li>You must be at least 18 and able to enter a contract for your business.</li>
        <li>Keep your sign-in secure. You are responsible for what happens under your account.</li>
        <li>Give us correct information, including a GSTIN if you add one.</li>
      </ul>
      <h2>Free trial and plans</h2>
      <ul>
        <li>The profit calculator is free for every account, with no time limit. No card is needed.</li>
        <li>Every new account also gets a 15 day free trial of order and label automation.</li>
        <li>The Pro plan adds order and label automation and costs ₹1,999 a month plus GST at the rate in force (18% today).</li>
        <li>Enterprise is priced by agreement.</li>
        <li>Until online payment is available, we take payment by UPI or bank transfer and switch your plan on. We will confirm the amount and the dates in writing.</li>
        <li>When the trial or a paid period ends, order and label automation pauses. The profit calculator keeps working, and automation resumes when you pay.</li>
        <li>We may change prices for future periods and will tell you first.</li>
      </ul>
      <h2>Your data</h2>
      <p>The reports and figures you upload remain yours. You allow us to store and process them only to provide {PRODUCT} to you, as described in our Privacy Policy.</p>
      <h2>Using it properly</h2>
      <p>Do not misuse the service: no attempts to break into it or see another seller’s data, no unlawful content, no uploading anything you have no right to share, and no overloading our systems.</p>
      <h2>Accuracy</h2>
      <p>Profit figures depend on the reports and costs you provide. We work hard to make the sums correct, but {PRODUCT} is not tax, accounting or legal advice. Please check anything important, such as GST filings, with your accountant.</p>
      <h2>Availability</h2>
      <p>We aim to keep {PRODUCT} running but cannot promise it will always be available or error-free. We may pause it briefly for maintenance.</p>
      <h2>Our responsibility</h2>
      <p>To the extent the law allows, we are not liable for indirect losses, lost profits or lost business. Our total liability to you for any claim is limited to the amount you paid us in the three months before the claim.</p>
      <h2>Ending the agreement</h2>
      <p>You can stop using {PRODUCT} at any time and ask us to delete your data. We may suspend or end an account that breaks these terms, and will tell you why.</p>
      <h2>Law and disputes</h2>
      <p>These terms are governed by the laws of India{COMPANY.city ? `, and the courts at ${COMPANY.city} have jurisdiction` : ''}. Please write to us first so we can try to sort things out: {mail()}.</p>
      {(COMPANY.name || COMPANY.address || COMPANY.gstin) && (
        <p className="muted small">{[COMPANY.name, COMPANY.address, COMPANY.gstin && `GSTIN ${COMPANY.gstin}`].filter(Boolean).join(' · ')}</p>
      )}
    </Page>
  )
}

export function Refunds(props) {
  return (
    <Page title="Refund Policy" {...props}>
      <p>We want you to pay only for what is useful to you. This is how refunds work.</p>
      <h2>Free trial</h2>
      <p>The profit calculator is free, and so is the 15 day trial of order and label automation, so there is nothing to refund. We never charge you automatically at the end of the trial.</p>
      <h2>Pro plan</h2>
      <ul>
        <li>Pro is paid month by month, in advance. You choose to pay; nothing renews by itself.</li>
        <li>If you ask within 7 days of your first payment and have not found {PRODUCT} useful, we will refund that payment in full.</li>
        <li>After that, a month that has started is not refunded, but you can stop at any time and simply not pay for the next one.</li>
      </ul>
      <h2>When we refund regardless</h2>
      <ul>
        <li>We charged you more than the agreed amount, or twice.</li>
        <li>A fault on our side stopped you using {PRODUCT} for a long period. We will refund or extend your plan for the affected days, as you prefer.</li>
      </ul>
      <h2>Enterprise and set-up work</h2>
      <p>Refunds for Enterprise plans and one-time set-up work, such as installing order and label automation, are as agreed in writing when we quote them.</p>
      <h2>How to ask, and how long it takes</h2>
      <p>Write to {mail()} with the email you signed in with and the payment details. We reply within 2 working days and send approved refunds back to the account or UPI ID you paid from within 7 working days.</p>
      <p className="muted small">GST charged on a refunded amount is refunded with it.</p>
    </Page>
  )
}

export function Contact({ theme, onToggleTheme, signedIn }) {
  const wa = whatsappLink()
  return (
    <Page title="Contact us" updated={false} theme={theme} onToggleTheme={onToggleTheme} signedIn={signedIn}>
      <p>Questions about {PRODUCT}, your plan, or setting up order and label automation? We are happy to help.</p>
      {hasContact() ? (
        <div className="contact-cards">
          {wa && (
            <a className="card contact-card" href={wa} target="_blank" rel="noopener noreferrer">
              <b>WhatsApp</b>
              <span className="muted">Message us for the quickest reply</span>
              <span>+{COMPANY.whatsapp.replace(/\D/g, '')}</span>
            </a>
          )}
          {COMPANY.email && (
            <a className="card contact-card" href={`mailto:${COMPANY.email}`}>
              <b>Email</b>
              <span className="muted">We reply within 2 working days</span>
              <span>{COMPANY.email}</span>
            </a>
          )}
          {COMPANY.phone && (
            <a className="card contact-card" href={`tel:${COMPANY.phone.replace(/\s/g, '')}`}>
              <b>Phone</b>
              <span className="muted">{COMPANY.hours}</span>
              <span>{COMPANY.phone}</span>
            </a>
          )}
          <a className="card contact-card" href={YOUTUBE_CHANNEL} target="_blank" rel="noopener noreferrer">
            <b>YouTube</b>
            <span className="muted">How-to videos and updates</span>
            <span>youtube.com/@Tamqor</span>
          </a>
        </div>
      ) : (
        <div className="card">
          <p>Our contact details are being added to this page. If you already have an account, open <b>Plan &amp; billing</b> in the app and send us a request there. We will call you back.</p>
        </div>
      )}
      {(COMPANY.name || COMPANY.address) && (
        <div className="card contact-company">
          <b>{COMPANY.name}</b>
          {COMPANY.address && <p>{COMPANY.address}</p>}
          {COMPANY.gstin && <p className="muted small">GSTIN {COMPANY.gstin}</p>}
          {COMPANY.hours && <p className="muted small">Support hours: {COMPANY.hours}</p>}
        </div>
      )}
    </Page>
  )
}
