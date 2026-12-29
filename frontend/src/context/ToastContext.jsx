import { createContext, useCallback, useContext, useMemo, useState } from 'react'

const ToastContext = createContext(null)

let toastId = 0

export function ToastProvider({ children }) {
  const [toasts, setToasts] = useState([])

  const removeToast = useCallback((id) => {
    setToasts((prev) => prev.filter((t) => t.id !== id))
  }, [])

  const showToast = useCallback((message, type = 'info') => {
    const id = ++toastId
    setToasts((prev) => [...prev, { id, message, type }])
    setTimeout(() => removeToast(id), 4000)
  }, [removeToast])

  const value = useMemo(
    () => ({ showToast, success: (msg) => showToast(msg, 'success'), error: (msg) => showToast(msg, 'error') }),
    [showToast]
  )

  return (
    <ToastContext.Provider value={value}>
      {children}
      <div className="fixed bottom-4 right-4 z-50 flex flex-col gap-2">
        {toasts.map((toast) => (
          <div
            key={toast.id}
            className={`min-w-64 rounded-none border border-ink bg-surface px-4 py-3 text-sm text-ink ${
              toast.type === 'error'
                ? 'border-l-4 border-l-accent-red'
                : toast.type === 'success'
                  ? 'border-l-4 border-l-ink'
                  : 'border-l-4 border-l-accent-blue'
            }`}
          >
            <span className="mr-2 font-mono text-[10px] font-semibold uppercase tracking-widest text-muted">
              {toast.type === 'error' ? 'ERR' : toast.type === 'success' ? 'OK' : 'INFO'}
            </span>
            {toast.message}
          </div>
        ))}
      </div>
    </ToastContext.Provider>
  )
}

export function useToast() {
  const ctx = useContext(ToastContext)
  if (!ctx) throw new Error('useToast must be used within ToastProvider')
  return ctx
}
