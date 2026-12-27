import { Wedges } from '../components/Wedges'
import SiteHeader from './SiteHeader'
import { AUTOMATION, FAQ, FEATURES, HOW_TO_VIDEO_ID, PLANS, STEPS } from './content'
import { go } from './route'
import SiteFooter from './SiteFooter'
import { startLabel, startTarget, useSignupMode } from './signup'

const scrollTo = (id) => document.getElementById(id)?.scrollIntoView({ behavior: 'smooth', block: 'start' })

function Preview() {
  // Static sample figures for illustration only.
  const rows = [
    ['Listing A', '₹1,24,500', '₹18,240'],
    ['Listing B', '₹86,300', '₹6,115'],
    ['Listing C', '₹41,900', '-₹2,380'],
  ]
  return (
    <div className="preview card" aria-label="Sample dashboard">
      <div className="preview-top">
        <span className="chip">Sample data</span>
        <span className="muted small">Profit & loss</span>
      </div>
      <div className="preview-kpis">
        <div><span className="muted small">Sales</span><b>₹2,52,700</b></div>
        <div><span className="muted small">Profit</span><b className="pos">₹21,975</b></div>
      </div>
      <table>
        <tbody>
          {rows.map(([n, s, p]) => (
            <tr key={n}>
              <td className="left">{n}</td>
              <td>{s}</td>
              <td className={p.startsWith('-') ? 'neg strong' : 'strong'}>{p}</td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

export default function Landing({ theme, onToggleTheme, signedIn }) {
  const { inviteOnly } = useSignupMode()
  const start = startTarget(inviteOnly)
  return (
    <div className="site">
      <SiteHeader theme={theme} onToggleTheme={onToggleTheme} signedIn={signedIn} onScroll={scrollTo} />

      <section className="hero">
        <div className="hero-copy">
          <span className="eyebrow">AI commerce OS for e-commerce sellers</span>
          <h1>Know what you really earn on every listing.</h1>
          <p className="lead">
            Tamqor brings your orders, settlements and costs into one ledger, so you see profit after fees, returns, ads and GST, not just sales.
          </p>
          <div className="hero-cta">
            <button className="primary big" onClick={() => go(signedIn ? '/app' : start)}>{signedIn ? 'Open dashboard' : startLabel(inviteOnly, 'Get started')}</button>
            <button className="big" onClick={() => go('/try')}>Try it in 2 minutes</button>
            <button className="big ghost" onClick={() => scrollTo('how')}>See how it works</button>
          </div>
          <p className="muted small">Works with Flipkart and Meesho reports. Amazon is planned.</p>
        </div>
        <div className="hero-art">
          <Preview />
          <span className="hero-wedges"><Wedges /></span>
        </div>
      </section>

      <section id="features" className="section">
        <h2>Everything a seller checks every month</h2>
        <div className="feature-grid">
          {FEATURES.map((f) => (
            <article key={f.title} className="card feature">
              <span className={`status ${f.status === 'Live' ? 'live' : ''}`}>{f.status}</span>
              <h3>{f.title}</h3>
              <p className="muted">{f.text}</p>
            </article>
          ))}
        </div>
      </section>

      <section id="how" className="section alt">
        <h2>How it works</h2>
        <ol className="steps">
          {STEPS.map((s) => (
            <li key={s.n} className="card">
              <span className="step-n">{s.n}</span>
              <h3>{s.title}</h3>
              <p className="muted">{s.text}</p>
            </li>
          ))}
        </ol>
        <div className="how-video">
          <h3>Watch how to use Tamqor</h3>
          <iframe
            src={`https://www.youtube-nocookie.com/embed/${HOW_TO_VIDEO_ID}`}
            title="How to use Tamqor"
            loading="lazy"
            referrerPolicy="strict-origin-when-cross-origin"
            allow="accelerometer; encrypted-media; gyroscope; picture-in-picture; web-share"
            allowFullScreen
          />
        </div>
      </section>

      <section id="automation" className="section">
        <h2>{AUTOMATION.title}</h2>
        <p className="muted section-sub">{AUTOMATION.lead}</p>
        <ol className="steps">
          {AUTOMATION.steps.map((st, i) => (
            <li key={st.title} className="card">
              <span className="step-n">{i + 1}</span>
              <h3>{st.title}</h3>
              <p className="muted">{st.text}</p>
            </li>
          ))}
        </ol>
        <div className="card automation-note">
          <span className="status">{AUTOMATION.status}</span>
          <p>{AUTOMATION.note}</p>
          <button className="primary" onClick={() => go('/contact')}>{AUTOMATION.cta}</button>
        </div>
      </section>

      <section id="pricing" className="section alt">
        <h2>Simple pricing</h2>
        <p className="muted section-sub">
          {inviteOnly ? 'Tamqor is invite-only for now. Invited sellers get the profit calculator free, and 15 days of order and label automation.' : 'The profit calculator is free. Order and label automation is free for 15 days, then Pro.'} Prices are in rupees; 18% GST is added to Pro.
        </p>
        <div className="plans">
          {PLANS.map((p) => (
            <article key={p.id} className={`card plan ${p.featured ? 'featured' : ''}`}>
              {p.featured && <span className="status live">Most popular</span>}
              <h3>{p.name}</h3>
              <p className="muted">{p.blurb}</p>
              <p className="price"><b>{p.price}</b> <span className="muted">{p.per}</span></p>
              <ul>
                {p.items.map((i) => <li key={i}>{i}</li>)}
              </ul>
              <button className={p.featured ? 'primary' : ''} onClick={() => go(p.id === 'enterprise' ? '/contact' : start)}>{p.id === 'enterprise' ? p.cta : startLabel(inviteOnly, p.cta)}</button>
            </article>
          ))}
        </div>
      </section>

      <section id="faq" className="section">
        <h2>Questions</h2>
        <div className="faq">
          {FAQ.map((f) => (
            <details key={f.q} className="card">
              <summary>{f.q}</summary>
              <p className="muted">{f.a}</p>
            </details>
          ))}
        </div>
      </section>

      <section className="cta-band">
        <h2>Start with last month’s reports</h2>
        <p>Upload them and see where the money went.</p>
        <button className="primary big" onClick={() => go(signedIn ? '/app' : start)}>{signedIn ? 'Open dashboard' : startLabel(inviteOnly, 'Create your account')}</button>
      </section>

      <SiteFooter />
    </div>
  )
}
