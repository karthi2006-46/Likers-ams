import { CornerDownLeft, Search } from 'lucide-react'
import { useEffect, useMemo, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { sectionsForRole, type AppRole, type NavItem } from '../../app/navigation'
import { cn } from '../../lib/cn'
import { Modal } from '../ui/Modal'

export function SearchCommand({
  onClose,
  open,
  role,
}: {
  onClose: () => void
  open: boolean
  role: AppRole
}) {
  const navigate = useNavigate()
  const [query, setQuery] = useState('')
  const [activeIndex, setActiveIndex] = useState(0)

  const items = useMemo<NavItem[]>(
    () => sectionsForRole(role).flatMap((section) => section.items),
    [role],
  )

  const results = useMemo(() => {
    const normalized = query.trim().toLowerCase()
    if (!normalized) return items
    return items.filter((item) =>
      `${item.label} ${item.description}`.toLowerCase().includes(normalized),
    )
  }, [items, query])

  useEffect(() => {
    if (open) {
      setQuery('')
      setActiveIndex(0)
    }
  }, [open])

  useEffect(() => {
    setActiveIndex(0)
  }, [query])

  function choose(item: NavItem | undefined) {
    if (!item) return
    navigate(item.to)
    onClose()
  }

  return (
    <Modal
      description="Jump to any page available to your role."
      onClose={onClose}
      open={open}
      size="md"
      title="Search workspace"
    >
      <div className="relative">
        <Search
          aria-hidden="true"
          className="pointer-events-none absolute left-3 top-1/2 size-4 -translate-y-1/2 text-slate-400"
        />
        <input
          aria-activedescendant={
            results.length > 0 ? `search-result-${results[Math.min(activeIndex, results.length - 1)]?.to}` : undefined
          }
          aria-controls="workspace-search-results"
          aria-expanded="true"
          aria-label="Search pages"
          autoComplete="off"
          className="min-h-11 w-full rounded-lg border border-slate-200 bg-white pl-10 pr-3 text-sm text-ink shadow-sm transition placeholder:text-faint focus:border-brand-500 focus:outline-none focus:ring-4 focus:ring-brand-500/10"
          data-autofocus
          onChange={(event) => setQuery(event.target.value)}
          onKeyDown={(event) => {
            if (event.key === 'ArrowDown') {
              event.preventDefault()
              setActiveIndex((current) => Math.min(current + 1, results.length - 1))
            } else if (event.key === 'ArrowUp') {
              event.preventDefault()
              setActiveIndex((current) => Math.max(current - 1, 0))
            } else if (event.key === 'Home') {
              event.preventDefault()
              setActiveIndex(0)
            } else if (event.key === 'End') {
              event.preventDefault()
              setActiveIndex(Math.max(results.length - 1, 0))
            } else if (event.key === 'Enter') {
              event.preventDefault()
              choose(results[Math.min(activeIndex, results.length - 1)])
            }
          }}
          placeholder="Search pages, modules and tools…"
          role="combobox"
          value={query}
        />
      </div>
      <div
        aria-label="Search results"
        className="mt-3 max-h-80 overflow-y-auto rounded-lg border border-slate-100"
        id="workspace-search-results"
        role="listbox"
      >
        {results.length === 0 ? (
          <p className="px-4 py-8 text-center text-sm text-muted">
            No pages match “{query}”. Try a different search.
          </p>
        ) : (
          results.map((item, index) => {
            const Icon = item.icon
            const selected = index === Math.min(activeIndex, results.length - 1)
            return (
              <button
                aria-selected={selected}
                className={cn(
                  'flex w-full items-center gap-3 border-b border-slate-50 px-3 py-2.5 text-left last:border-b-0',
                  selected ? 'bg-brand-50/70' : 'bg-white hover:bg-slate-50',
                )}
                id={`search-result-${item.to}`}
                key={`${item.to}-${item.label}`}
                onClick={() => choose(item)}
                onMouseEnter={() => setActiveIndex(index)}
                role="option"
                type="button"
              >
                <span
                  className={cn(
                    'inline-flex size-8 shrink-0 items-center justify-center rounded-lg',
                    selected ? 'bg-white text-brand-600 shadow-sm' : 'bg-slate-100 text-slate-500',
                  )}
                >
                  <Icon aria-hidden="true" className="size-4" />
                </span>
                <span className="min-w-0 flex-1">
                  <span className="block text-sm font-medium text-ink">{item.label}</span>
                  <span className="block truncate text-xs text-muted">{item.description}</span>
                </span>
                {selected && (
                  <CornerDownLeft aria-hidden="true" className="size-3.5 shrink-0 text-slate-400" />
                )}
              </button>
            )
          })
        )}
      </div>
      <p className="mt-3 flex flex-wrap items-center gap-x-4 gap-y-1 text-[11px] text-slate-400">
        <span>↑ ↓ to navigate</span>
        <span>Enter to open</span>
        <span>Esc to close</span>
      </p>
    </Modal>
  )
}
