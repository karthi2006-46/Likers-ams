import { AlertTriangle, Info, X } from 'lucide-react'
import {
  createContext,
  useCallback,
  useContext,
  useEffect,
  useMemo,
  useRef,
  useState,
  type ReactNode,
} from 'react'
import { cn } from '../../lib/cn'

type ToastTone = 'success' | 'error' | 'info'

interface ToastOptions {
  title: string
  description?: string
  tone?: ToastTone
}

interface ToastItem extends ToastOptions {
  id: number
}

interface ToastContextValue {
  toast: (options: ToastOptions) => void
}

const ToastContext = createContext<ToastContextValue>({ toast: () => undefined })

export function useToast(): ToastContextValue {
  return useContext(ToastContext)
}

export function ToastProvider({ children }: { children: ReactNode }) {
  const [items, setItems] = useState<ToastItem[]>([])
  const counter = useRef(0)

  const dismiss = useCallback((id: number) => {
    setItems((current) => current.filter((item) => item.id !== id))
  }, [])

  const toast = useCallback((options: ToastOptions) => {
    counter.current += 1
    setItems((current) => [...current.slice(-3), { ...options, id: counter.current }])
  }, [])

  const value = useMemo(() => ({ toast }), [toast])

  return (
    <ToastContext.Provider value={value}>
      {children}
      <div
        aria-live="polite"
        className="pointer-events-none fixed bottom-4 right-4 z-[90] flex w-[min(24rem,calc(100vw-2rem))] flex-col gap-2"
      >
        {items.map((item) => (
          <ToastCard item={item} key={item.id} onDismiss={() => dismiss(item.id)} />
        ))}
      </div>
    </ToastContext.Provider>
  )
}

const tones: Record<ToastTone, { card: string; icon: string }> = {
  success: { card: 'border-emerald-200', icon: 'bg-emerald-50 text-emerald-600' },
  error: { card: 'border-red-200', icon: 'bg-red-50 text-red-600' },
  info: { card: 'border-sky-200', icon: 'bg-sky-50 text-sky-600' },
}

function ToastCard({ item, onDismiss }: { item: ToastItem; onDismiss: () => void }) {
  const tone = item.tone ?? 'info'

  useEffect(() => {
    const timer = window.setTimeout(onDismiss, 6000)
    return () => window.clearTimeout(timer)
  }, [onDismiss])

  const Icon = tone === 'error' ? AlertTriangle : Info

  return (
    <div
      className={cn(
        'pointer-events-auto flex items-start gap-3 rounded-xl border bg-white p-3.5 shadow-pop animate-slide-up',
        tones[tone].card,
      )}
      role={tone === 'error' ? 'alert' : 'status'}
    >
      <span className={cn('mt-0.5 inline-flex size-8 shrink-0 items-center justify-center rounded-lg', tones[tone].icon)}>
        <Icon aria-hidden="true" className="size-4" />
      </span>
      <div className="min-w-0 flex-1">
        <p className="text-sm font-semibold text-ink">{item.title}</p>
        {item.description && <p className="mt-0.5 text-xs leading-5 text-muted">{item.description}</p>}
      </div>
      <button
        aria-label="Dismiss notification"
        className="rounded-md p-1 text-slate-400 transition hover:bg-slate-100 hover:text-slate-600 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
        onClick={onDismiss}
        type="button"
      >
        <X aria-hidden="true" className="size-3.5" />
      </button>
    </div>
  )
}
