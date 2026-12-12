import type { ReactNode } from 'react'
import { Card, CardHeader } from './Card'
import { EmptyState } from './States'

export function ChartContainer({
  actions,
  children,
  className,
  description,
  empty,
  height = 280,
  summary,
  title,
}: {
  actions?: ReactNode
  children: ReactNode
  className?: string
  description?: ReactNode
  empty?: boolean
  height?: number
  summary?: string
  title: string
}) {
  return (
    <Card className={className}>
      <CardHeader action={actions} description={description} title={title} />
      <div
        aria-label={summary ?? title}
        className="relative px-3 pb-4 pt-5 sm:px-5"
        role="img"
        style={{ height }}
      >
        {empty ? (
          <EmptyState
            className="h-full py-0"
            description="Recorded data for this period will appear here."
            title="Nothing to chart yet"
          />
        ) : (
          children
        )}
      </div>
      {summary && <p className="sr-only">{summary}</p>}
    </Card>
  )
}
