import type { ReactNode } from 'react'
import { cn } from '../../lib/cn'

export interface TabDefinition {
  id: string
  label: string
  badge?: ReactNode
}

export function Tabs({
  ariaLabel,
  className,
  onChange,
  tabs,
  value,
}: {
  ariaLabel: string
  className?: string
  onChange: (id: string) => void
  tabs: TabDefinition[]
  value: string
}) {
  return (
    <div
      aria-label={ariaLabel}
      className={cn('flex gap-1 overflow-x-auto border-b border-slate-200', className)}
      role="tablist"
    >
      {tabs.map((tab) => {
        const selected = tab.id === value
        return (
          <button
            aria-controls={`tabpanel-${tab.id}`}
            aria-selected={selected}
            className={cn(
              'relative inline-flex min-h-11 shrink-0 items-center gap-2 px-3.5 text-[13px] font-semibold transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary focus-visible:ring-offset-2',
              selected ? 'text-brand-700' : 'text-slate-500 hover:text-slate-800',
            )}
            id={`tab-${tab.id}`}
            key={tab.id}
            onClick={() => onChange(tab.id)}
            role="tab"
            tabIndex={selected ? 0 : -1}
            type="button"
          >
            {tab.label}
            {tab.badge}
            <span
              aria-hidden="true"
              className={cn(
                'absolute inset-x-2 bottom-0 h-0.5 rounded-full transition-colors',
                selected ? 'bg-primary' : 'bg-transparent',
              )}
            />
          </button>
        )
      })}
    </div>
  )
}

export function TabPanel({
  children,
  className,
  id,
}: {
  children: ReactNode
  className?: string
  id: string
}) {
  return (
    <div
      aria-labelledby={`tab-${id}`}
      className={cn('pt-5', className)}
      id={`tabpanel-${id}`}
      role="tabpanel"
      tabIndex={0}
    >
      {children}
    </div>
  )
}
