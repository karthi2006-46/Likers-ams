import { Search, X } from 'lucide-react'
import { useId } from 'react'
import { cn } from '../../lib/cn'

export function SearchInput({
  className,
  id,
  label = 'Search',
  onValueChange,
  placeholder = 'Search…',
  value,
}: {
  className?: string
  id?: string
  label?: string
  onValueChange: (value: string) => void
  placeholder?: string
  value: string
}) {
  const generatedId = useId()
  const inputId = id ?? generatedId

  return (
    <div className={cn('relative', className)}>
      <label className="sr-only" htmlFor={inputId}>
        {label}
      </label>
      <Search
        aria-hidden="true"
        className="pointer-events-none absolute left-3 top-1/2 size-4 -translate-y-1/2 text-slate-400"
      />
      <input
        autoComplete="off"
        className="min-h-10 w-full rounded-lg border border-slate-200 bg-white pl-9 pr-9 text-sm text-ink shadow-sm transition placeholder:text-faint focus:border-brand-500 focus:outline-none focus:ring-4 focus:ring-brand-500/10 [&::-webkit-search-cancel-button]:hidden"
        id={inputId}
        onChange={(event) => onValueChange(event.target.value)}
        placeholder={placeholder}
        type="search"
        value={value}
      />
      {value && (
        <button
          aria-label="Clear search"
          className="absolute right-1.5 top-1/2 inline-flex size-7 -translate-y-1/2 items-center justify-center rounded-md text-slate-400 transition hover:bg-slate-100 hover:text-slate-600 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
          onClick={() => onValueChange('')}
          type="button"
        >
          <X aria-hidden="true" className="size-3.5" />
        </button>
      )}
    </div>
  )
}
