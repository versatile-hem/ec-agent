import { useCallback, useEffect, useRef, useState } from 'react'

/** Loads something on arrival and again on demand; with `every` (ms) it also refreshes quietly in the background. */
export default function useLoad(loader, every = 0) {
  const [data, setData] = useState(null)
  const [error, setError] = useState('')
  const [loading, setLoading] = useState(true)
  const ref = useRef(loader)
  useEffect(() => {
    ref.current = loader
  })
  const reload = useCallback(async () => {
    try {
      setData(await ref.current())
      setError('')
    } catch (e) {
      setError(e.message)
    } finally {
      setLoading(false)
    }
  }, [])
  useEffect(() => {
    // eslint-disable-next-line react-hooks/set-state-in-effect
    reload()
    if (!every) return undefined
    const t = setInterval(reload, every)
    return () => clearInterval(t)
  }, [reload, every])
  return { data, error, loading, reload }
}
