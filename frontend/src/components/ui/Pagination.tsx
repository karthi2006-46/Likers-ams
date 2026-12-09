import { ChevronLeft, ChevronRight } from 'lucide-react'
import { cn } from '../../lib/cn'

export function Pagination({
  className,
  onPageChange,
  page,
  pageSize,
  totalElements,
  totalPages,
}: {
  className?: string
  onPageChange: (page: number) => void
  page: number
  pageSize?: number
  totalElements?: number
  totalPages: number
}) {
  const safeTotalPages = Math.max(totalPages, 1)
  const windowStart = Math.max(0, Math.min(page - 2, safeTotalPages - 5))
  const pageNumbers = Array.from(
    { length: Math.min(5, safeTotalPages) },
    (_, index) => windowStart + index,
  ).filter((value) => value < safeTotalPages)

  const showSummary = totalElements !== undefined && pageSize !== undefined
  const total = totalElements ?? 0
  const from = total === 0 ? 0 : page * (pageSize ?? 0) + 1
  const to = total === 0 ? 0 : Math.min((page + 1) * (pageSize ?? 0), total)

  return (
    <nav
      aria-label="Pagination"
      className={cn(
        'flex flex-col items-center justify-between gap-3 sm:flex-row',
        className,
      )}
    >
      <p className="text-[13px] text-muted">
        {showSummary
          ? `Showing ${from.toLocaleString()}–${to.toLocaleString()} of ${total.toLocaleString()}`
          : `Page ${page + 1} of ${safeTotalPages}`}
      </p>
      <div className="flex items-center gap-1.5">
        <button
          aria-label="Go to previous page"
          className="inline-flex size-8 items-center justify-center rounded-lg border border-slate-200 bg-white text-slate-600 transition hover:bg-slate-50 disabled:cursor-not-allowed disabled:opacity-40 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
          disabled={page <= 0}
          onClick={() => onPageChange(page - 1)}
          type="button"
        >
          <ChevronLeft aria-hidden="true" className="size-4" />
        </button>
        {pageNumbers.map((pageNumber) => (
          <button
            aria-current={pageNumber === page ? 'page' : undefined}
            aria-label={`Go to page ${pageNumber + 1}`}
            className={cn(
              'inline-flex size-8 items-center justify-center rounded-lg border text-xs font-semibold transition focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary',
              pageNumber === page
                ? 'border-primary bg-primary text-white'
                : 'border-slate-200 bg-white text-slate-600 hover:bg-slate-50',
            )}
            key={pageNumber}
            onClick={() => onPageChange(pageNumber)}
            type="button"
          >
            {pageNumber + 1}
          </button>
        ))}
        <button
          aria-label="Go to next page"
          className="inline-flex size-8 items-center justify-center rounded-lg border border-slate-200 bg-white text-slate-600 transition hover:bg-slate-50 disabled:cursor-not-allowed disabled:opacity-40 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
          disabled={page + 1 >= safeTotalPages}
          onClick={() => onPageChange(page + 1)}
          type="button"
        >
          <ChevronRight aria-hidden="true" className="size-4" />
        </button>
      </div>
    </nav>
  )
}
