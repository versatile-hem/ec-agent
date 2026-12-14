import { useEffect, useId, useRef, useState } from 'react'
import { InfoIcon } from './Icons'

/** Small (i) icon. Hover, focus or click shows a one-line explanation. Esc or an outside click closes it. */
export default function InfoTip({ text, label }) {
  const [open, setOpen] = useState(false)
  const [pos, setPos] = useState({ top: 0, left: 0 })
  const btn = useRef(null)
  const id = useId()

  const show = () => {
    const r = btn.current.getBoundingClientRect()
    const width = 280
    setPos({ top: r.bottom + 8, left: Math.max(8, Math.min(r.left + r.width / 2 - width / 2, window.innerWidth - width - 8)) })
    setOpen(true)
  }

  useEffect(() => {
    if (!open) return
    const close = (e) => {
      if (e.type === 'keydown' && e.key !== 'Escape') return
      if (e.type === 'mousedown' && btn.current?.contains(e.target)) return
      setOpen(false)
    }
    document.addEventListener('mousedown', close)
    document.addEventListener('keydown', close)
    window.addEventListener('scroll', close, true)
    return () => {
      document.removeEventListener('mousedown', close)
      document.removeEventListener('keydown', close)
      window.removeEventListener('scroll', close, true)
    }
  }, [open])

  if (!text) return null
  return (
    <span className="infotip">
      <button
        ref={btn}
        type="button"
        className="info-btn"
        aria-label={`What is ${label}?`}
        aria-describedby={open ? id : undefined}
        aria-expanded={open}
        onMouseEnter={show}
        onMouseLeave={() => setOpen(false)}
        onFocus={show}
        onBlur={() => setOpen(false)}
        onClick={(e) => {
          e.stopPropagation()
          if (open) setOpen(false)
          else show()
        }}
      >
        <InfoIcon />
      </button>
      {open && (
        <span id={id} role="tooltip" className="tip" style={{ top: pos.top, left: pos.left }}>
          {text}
        </span>
      )}
    </span>
  )
}
