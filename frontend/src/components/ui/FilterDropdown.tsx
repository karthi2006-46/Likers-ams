import { ChevronDown, type LucideIcon } from 'lucide-react'
import { useId } from 'react'
import { cn } from '../../lib/cn'

export interface FilterOption {
  label: string
  value: string
}

export function FilterDropdown({
  className,
  hideLabel = false,
  icon: Icon,
  label,
  onChange,
  options,
  value,
}: {
  className?: string
  hideLabel?: boolean
  icon?: LucideIcon
  label: string
  onChange: (value: string) => void
  options: FilterOption[]
  value: string
}) {
  const id = useId()
  return (
    <div className={cn('flex items-center gap-2', className)}>
      <label
        className={cn(
          'shrink-0 text-[13px] font-medium text-slate-700',
          hideLabel && 'sr-only',
        )}
        htmlFor={id}
      >
        {label}
      </label>
      <div className="relative min-w-0 flex-1">
        {Icon && (
          <Icon
            aria-hidden="true"
            className="pointer-events-none absolute left-2.5 top-1/2 size-4 -translate-y-1/2 text-slate-400"
          />
        )}
        <select
          className={cn(
            'min-h-10 w-full appearance-none rounded-lg border border-slate-200 bg-white py-2 pl-3 pr-8 text-[13px] font-medium text-slate-700 shadow-sm transition focus:border-brand-500 focus:outline-none focus:ring-4 focus:ring-brand-500/10',
            Icon && 'pl-8',
          )}
          id={id}
          onChange={(event) => onChange(event.target.value)}
          value={value}
        >
          {options.map((option) => (
            <option key={option.value} value={option.value}>
              {option.label}
            </option>
          ))}
        </select>
        <ChevronDown
          aria-hidden="true"
          className="pointer-events-none absolute right-2.5 top-1/2 size-4 -translate-y-1/2 text-slate-400"
        />
      </div>
    </div>
  )
}
