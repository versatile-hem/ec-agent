import { COMPANY, PRODUCT } from './company'
import { YOUTUBE_CHANNEL } from './content'
import { go } from './route'

const YEAR = new Date().getFullYear()
const LINKS = [
  ['Privacy Policy', '/privacy'],
  ['Terms of Service', '/terms'],
  ['Refund Policy', '/refunds'],
  ['Contact', '/contact'],
]

/** The same footer on the landing page and every public page: legal links, who we are, how to reach us. */
export default function SiteFooter() {
  return (
    <footer className="site-footer">
      <div className="footer-main">
        <div>
          <b>{PRODUCT}</b>
          <p className="muted small">
            © {YEAR} {COMPANY.name || PRODUCT}
            {COMPANY.address ? <><br />{COMPANY.address}</> : null}
          </p>
          {COMPANY.email && (
            <p className="small">Write to us: <a href={`mailto:${COMPANY.email}`}>{COMPANY.email}</a></p>
          )}
          <p className="muted small">From “tamkarum”, the Babylonian merchant.</p>
        </div>
        <nav aria-label="Legal and contact" className="footer-links">
          {LINKS.map(([label, path]) => (
            <a key={path} href={`#${path}`} onClick={() => window.scrollTo(0, 0)}>{label}</a>
          ))}
          <a href={YOUTUBE_CHANNEL} target="_blank" rel="noopener noreferrer">YouTube</a>
          <button type="button" className="link" onClick={() => go('/login')}>Log in</button>
        </nav>
      </div>
    </footer>
  )
}
