/** Three cuneiform-style wedges, used for empty states and loading. */
function Wedge({ w = 14, h = 22 }) {
  return (
    <svg width={w} height={h} viewBox="0 0 14 22" aria-hidden="true">
      <polygon points="1,1 13,1 7,21" />
    </svg>
  )
}

export function Wedges({ spin = false }) {
  return (
    <span className={`wedges ${spin ? 'spin' : ''}`} aria-hidden="true">
      <Wedge w={12} h={18} />
      <Wedge w={14} h={24} />
      <Wedge w={12} h={18} />
    </span>
  )
}

export function Loading({ text = 'Loading' }) {
  return (
    <div className="state" role="status">
      <Wedges spin />
      <span>{text}…</span>
    </div>
  )
}

export function EmptyState({ title, text }) {
  return (
    <div className="state">
      <Wedges />
      <strong>{title}</strong>
      {text && <span>{text}</span>}
    </div>
  )
}
