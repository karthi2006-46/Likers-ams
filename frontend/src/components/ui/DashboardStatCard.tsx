import type { ReactNode } from 'react'
import type { LucideIcon } from 'lucide-react'
import { cn } from '../../lib/cn'

const tones = {
  brand: 'bg-brand-50 text-brand-600 ring-brand-100',
  success: 'bg-emerald-50 text-emerald-600 ring-emerald-100',
  warning: 'bg-amber-50 text-amber-600 ring-amber-100',
  danger: 'bg-red-50 text-red-600 ring-red-100',
  info: 'bg-sky-50 text-sky-600 ring-sky-100',
  neutral: 'bg-slate-100 text-slate-600 ring-slate-200',
}

export function DashboardStatCard({
  className,
  detail,
  icon: Icon,
  label,
  tone = 'brand',
  value,
}: {
  className?: string
  detail?: ReactNode
  icon?: LucideIcon
  label: string
  tone?: keyof typeof tones
  value: ReactNode
}) {
  return (
    <div
      className={cn(
        'rounded-2xl border border-slate-200 bg-white p-5 shadow-card transition-shadow hover:shadow-raised',
        className,
      )}
    >
      <div className="flex items-start justify-between gap-3">
        <p className="text-[13px] font-medium text-slate-500">{label}</p>
        {Icon && (
          <span
            className={cn(
              'inline-flex size-9 shrink-0 items-center justify-center rounded-lg ring-1 ring-inset',
              tones[tone],
            )}
          >
            <Icon aria-hidden="true" className="size-[18px]" />
          </span>
        )}
      </div>
      <p className="mt-2 text-[28px] font-semibold leading-none tracking-[-0.03em] text-ink tabular">
        {value}
      </p>
      {detail && <div className="mt-3 text-xs leading-5 text-muted">{detail}</div>}
    </div>
  )
}
