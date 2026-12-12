import type { ReactNode } from 'react'
import type { LucideIcon } from 'lucide-react'
import { cn } from '../../lib/cn'
import { EmptyState, ErrorState } from './States'

export interface DataTableColumn<T> {
  id: string
  header: ReactNode
  cell: (row: T) => ReactNode
  className?: string
  headerClassName?: string
}

export function DataTable<T>({
  caption,
  columns,
  data,
  dense = false,
  emptyAction,
  emptyDescription,
  emptyIcon,
  emptyTitle,
  error,
  footer,
  getRowKey,
  isLoading = false,
  minWidthClassName = 'min-w-[720px]',
  onRetry,
  rowClassName,
}: {
  caption?: string
  columns: Array<DataTableColumn<T>>
  data: T[]
  dense?: boolean
  emptyAction?: ReactNode
  emptyDescription?: ReactNode
  emptyIcon?: LucideIcon
  emptyTitle: string
  error?: ReactNode
  footer?: ReactNode
  getRowKey: (row: T) => string | number
  isLoading?: boolean
  minWidthClassName?: string
  onRetry?: () => void
  rowClassName?: (row: T) => string | undefined
}) {
  if (error) {
    return (
      <div className="rounded-2xl border border-slate-200 bg-white p-5 shadow-card">
        <ErrorState description={error} onRetry={onRetry} title="Data could not be loaded" />
      </div>
    )
  }

  return (
    <div className="overflow-hidden rounded-2xl border border-slate-200 bg-white shadow-card">
      <div className="overflow-x-auto">
        <table aria-busy={isLoading || undefined} className={cn('w-full text-left', minWidthClassName)}>
          {caption && <caption className="sr-only">{caption}</caption>}
          <thead className="bg-slate-50/80">
            <tr>
              {columns.map((column) => (
                <th
                  className={cn(
                    'whitespace-nowrap border-b border-slate-200 px-4 text-[11px] font-semibold uppercase tracking-[0.06em] text-slate-500',
                    dense ? 'py-2.5' : 'py-3',
                    column.headerClassName,
                  )}
                  key={column.id}
                  scope="col"
                >
                  {column.header}
                </th>
              ))}
            </tr>
          </thead>
          <tbody className="divide-y divide-slate-100">
            {isLoading
              ? Array.from({ length: 5 }, (_, rowIndex) => (
                  <tr key={`skeleton-${rowIndex}`}>
                    {columns.map((column, columnIndex) => (
                      <td className={cn('px-4', dense ? 'py-2.5' : 'py-3.5')} key={column.id}>
                        <span
                          className={cn(
                            'block h-3.5 animate-pulse rounded bg-slate-100',
                            columnIndex === 0 ? 'w-40 max-w-full' : 'w-20 max-w-full',
                          )}
                        />
                      </td>
                    ))}
                  </tr>
                ))
              : data.map((row) => (
                  <tr
                    className={cn(
                      'transition-colors hover:bg-slate-50/70',
                      rowClassName?.(row),
                    )}
                    key={getRowKey(row)}
                  >
                    {columns.map((column) => (
                      <td
                        className={cn(
                          'px-4 align-middle text-sm text-slate-600',
                          dense ? 'py-2.5' : 'py-3.5',
                          column.className,
                        )}
                        key={column.id}
                      >
                        {column.cell(row)}
                      </td>
                    ))}
                  </tr>
                ))}
          </tbody>
        </table>
      </div>
      {isLoading && (
        <span className="sr-only" role="status">
          Loading records
        </span>
      )}
      {!isLoading && data.length === 0 && (
        <EmptyState
          action={emptyAction}
          description={emptyDescription}
          icon={emptyIcon}
          title={emptyTitle}
        />
      )}
      {footer}
    </div>
  )
}
