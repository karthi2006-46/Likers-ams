import { AlertCircle, Inbox, RefreshCw, type LucideIcon } from 'lucide-react'
import type { ReactNode } from 'react'
import { cn } from '../../lib/cn'
import { Button } from './Button'

export function LoadingSkeleton({
  className,
  label = 'Loading',
  lines = 3,
}: {
  className?: string
  label?: string
  lines?: number
}) {
  return (
    <div
      aria-label={label}
      className={cn('space-y-2.5', className)}
      role="status"
    >
      {Array.from({ length: lines }, (_, index) => (
        <div
          className={cn(
            'h-4 animate-pulse rounded-md bg-slate-100',
            index === lines - 1 && lines > 1 ? 'w-2/3' : 'w-full',
          )}
          key={index}
        />
      ))}
      <span className="sr-only">{label}</span>
    </div>
  )
}

export function PageLoading({ label = 'Loading page' }: { label?: string }) {
  return (
    <div className="space-y-5" role="status">
      <div className="space-y-2">
        <div className="h-3 w-24 animate-pulse rounded bg-slate-200" />
        <div className="h-8 w-64 animate-pulse rounded-lg bg-slate-200" />
        <div className="h-4 w-full max-w-xl animate-pulse rounded bg-slate-100" />
      </div>
      <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        {Array.from({ length: 4 }, (_, index) => (
          <div className="h-28 animate-pulse rounded-2xl border border-slate-200 bg-white" key={index} />
        ))}
      </div>
      <div className="h-72 animate-pulse rounded-2xl border border-slate-200 bg-white" />
      <span className="sr-only">{label}</span>
    </div>
  )
}

export function EmptyState({
  action,
  className,
  description,
  icon: Icon = Inbox,
  title,
}: {
  action?: ReactNode
  className?: string
  description?: ReactNode
  icon?: LucideIcon
  title: string
}) {
  return (
    <div className={cn('flex flex-col items-center justify-center px-6 py-12 text-center', className)}>
      <span className="inline-flex size-12 items-center justify-center rounded-2xl bg-brand-50 text-brand-600 ring-1 ring-inset ring-brand-100">
        <Icon aria-hidden="true" className="size-5" />
      </span>
      <h3 className="mt-4 text-sm font-semibold text-ink">{title}</h3>
      {description && <p className="mt-1 max-w-sm text-[13px] leading-5 text-muted">{description}</p>}
      {action && <div className="mt-4">{action}</div>}
    </div>
  )
}

export function ErrorState({
  className,
  description,
  onRetry,
  retryLabel = 'Try again',
  title = 'Something went wrong',
}: {
  className?: string
  description?: ReactNode
  onRetry?: () => void
  retryLabel?: string
  title?: string
}) {
  return (
    <div
      className={cn(
        'flex flex-col items-center justify-center rounded-xl border border-red-200 bg-red-50/60 px-6 py-10 text-center',
        className,
      )}
      role="alert"
    >
      <span className="inline-flex size-11 items-center justify-center rounded-xl bg-white text-red-600 ring-1 ring-inset ring-red-200">
        <AlertCircle aria-hidden="true" className="size-5" />
      </span>
      <h3 className="mt-3 text-sm font-semibold text-red-900">{title}</h3>
      {description && <p className="mt-1 max-w-md text-[13px] leading-5 text-red-800/80">{description}</p>}
      {onRetry && (
        <Button className="mt-4" icon={RefreshCw} onClick={onRetry} size="sm" variant="secondary">
          {retryLabel}
        </Button>
      )}
    </div>
  )
}
