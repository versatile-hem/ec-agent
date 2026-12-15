import { useCallback, useMemo, useRef, useState } from 'react'
import { ToastContext } from './toastContext'

/** Small messages in the corner. Errors stay a little longer and show the server's own words. */
export function ToastProvider({ children }) {
  const [items, setItems] = useState([])
  const id = useRef(0)
  const remove = useCallback((n) => setItems((list) => list.filter((t) => t.id !== n)), [])
  const push = useCallback(
    (kind, text) => {
      const n = ++id.current
      setItems((list) => [...list.slice(-3), { id: n, kind, text }])
      setTimeout(() => remove(n), kind === 'error' ? 8000 : 4000)
    },
    [remove],
  )
  const api = useMemo(() => ({ ok: (t) => push('ok', t), error: (t) => push('error', t) }), [push])
  return (
    <ToastContext.Provider value={api}>
      {children}
      <div className="toasts" role="status" aria-live="polite">
        {items.map((t) => (
          <div key={t.id} className={`toast ${t.kind}`}>
            <span>{t.text}</span>
            <button className="ghost" aria-label="Dismiss" onClick={() => remove(t.id)}>
              ×
            </button>
          </div>
        ))}
      </div>
    </ToastContext.Provider>
  )
}
