// Tiny hash router: #/ (landing), #/login, #/register, #/app.
import { useEffect, useState } from 'react'

const read = () => (window.location.hash.replace(/^#/, '') || '/').split('?')[0]
export const go = (path) => {
  window.location.hash = path
  window.scrollTo(0, 0)
}
export function useRoute() {
  const [route, setRoute] = useState(read)
  useEffect(() => {
    const on = () => setRoute(read())
    window.addEventListener('hashchange', on)
    return () => window.removeEventListener('hashchange', on)
  }, [])
  return route
}
