import type { ReactNode } from 'react'
import { cn } from '../../lib/cn'

const sides = {
  top: 'bottom-full left-1/2 mb-2 -translate-x-1/2',
  right: 'left-full top-1/2 ml-2 -translate-y-1/2',
  bottom: 'left-1/2 top-full mt-2 -translate-x-1/2',
  left: 'right-full top-1/2 mr-2 -translate-y-1/2',
}

export function Tooltip({
  children,
  className,
  label,
  side = 'top',
}: {
  children: ReactNode
  className?: string
  label: string
  side?: keyof typeof sides
}) {
  return (
    <span className={cn('group relative inline-flex', className)}>
      {children}
      <span
        className={cn(
          'pointer-events-none absolute z-[60] whitespace-nowrap rounded-md bg-slate-900 px-2 py-1 text-[11px] font-medium text-white opacity-0 shadow-lg transition-opacity duration-150 group-hover:opacity-100 group-focus-within:opacity-100',
          sides[side],
        )}
        role="tooltip"
      >
        {label}
      </span>
    </span>
  )
}
