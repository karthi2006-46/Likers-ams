import type { ReactNode } from 'react'
import { cn } from '../../lib/cn'

export function PageHeader({
  actions,
  className,
  description,
  eyebrow,
  meta,
  title,
}: {
  actions?: ReactNode
  className?: string
  description?: ReactNode
  eyebrow?: string
  meta?: ReactNode
  title: string
}) {
  return (
    <header className={cn('mb-6 sm:mb-7', className)}>
      <div className="flex flex-col justify-between gap-4 sm:flex-row sm:items-end">
        <div className="min-w-0">
          {eyebrow && (
            <p className="text-[11px] font-semibold uppercase tracking-[0.14em] text-brand-600">
              {eyebrow}
            </p>
          )}
          <h1 className="mt-1 text-[26px] font-semibold leading-tight tracking-[-0.025em] text-ink sm:text-[30px]">
            {title}
          </h1>
          {description && (
            <p className="mt-2 max-w-3xl text-sm leading-6 text-muted">{description}</p>
          )}
        </div>
        {actions && (
          <div className="flex flex-wrap items-center gap-2 sm:justify-end">{actions}</div>
        )}
      </div>
      {meta && <div className="mt-4 flex flex-wrap items-center gap-2">{meta}</div>}
    </header>
  )
}
