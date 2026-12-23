import { ChevronLeft, ChevronRight } from 'lucide-react'
import { Button } from './Button'

export function Pager({
  label,
  onPageChange,
  page,
  size,
  totalElements,
  totalPages,
}: {
  label: string
  onPageChange: (page: number) => void
  page: number
  size: number
  totalElements: number
  totalPages: number
}) {
  const from = totalElements === 0 ? 0 : page * size + 1
  const to = Math.min((page + 1) * size, totalElements)
  return (
    <div className="flex flex-wrap items-center justify-between gap-3 text-[12px] text-slate-500">
      <p>
        Showing {from}–{to} of {totalElements} {label}
      </p>
      <div className="flex items-center gap-2">
        <Button
          aria-label={`Previous ${label}`}
          disabled={page <= 0}
          icon={ChevronLeft}
          onClick={() => onPageChange(page - 1)}
          size="sm"
          variant="secondary"
        >
          Previous
        </Button>
        <span className="tabular">
          Page {page + 1} of {Math.max(totalPages, 1)}
        </span>
        <Button
          aria-label={`Next ${label}`}
          disabled={page + 1 >= totalPages}
          onClick={() => onPageChange(page + 1)}
          size="sm"
          variant="secondary"
        >
          Next
          <ChevronRight aria-hidden="true" className="size-4" />
        </Button>
      </div>
    </div>
  )
}
