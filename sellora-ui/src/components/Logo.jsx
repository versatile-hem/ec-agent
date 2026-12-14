/** Tamqor logo. The "q" is drawn so its tail becomes a gold cuneiform wedge. */

export function LogoIcon({ size = 36 }) {
  return (
    <svg className="logo-icon" width={size} height={size} viewBox="0 0 64 64" role="img" aria-label="Tamqor">
      <rect width="64" height="64" rx="14" fill="#13235a" stroke="#fbf8f2" strokeOpacity="0.28" strokeWidth="1.5" />
      <circle cx="30" cy="29" r="14" fill="none" stroke="#fbf8f2" strokeWidth="6" />
      <polygon points="33,34 42,30 55,57" fill="#b8901f" />
    </svg>
  )
}

export function Wordmark({ className = '' }) {
  return (
    <span className={`wordmark ${className}`} aria-label="Tamqor">
      <span aria-hidden="true">Tam</span>
      <svg aria-hidden="true" viewBox="0 0 20 46" style={{ height: '1.1em', width: '0.48em', verticalAlign: '-0.576em', margin: '0 0.02em' }}>
        <ellipse cx="9" cy="12" rx="6.6" ry="8.6" fill="none" stroke="currentColor" strokeWidth="2.8" />
        <line x1="16.4" y1="3.5" x2="16.4" y2="31" stroke="currentColor" strokeWidth="2.6" />
        <polygon points="13.8,31 19,31 16.4,44.5" fill="#b8901f" />
      </svg>
      <span aria-hidden="true">or</span>
    </span>
  )
}

export function Brand() {
  return (
    <div className="brand">
      <LogoIcon size={34} />
      <Wordmark />
    </div>
  )
}
