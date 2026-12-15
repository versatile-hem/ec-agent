import { createContext, useContext } from 'react'

export const ToastContext = createContext({ ok: () => {}, error: () => {} })
export const useToast = () => useContext(ToastContext)
