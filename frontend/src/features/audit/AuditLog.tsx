import { useQuery } from '@tanstack/react-query'
import {
  Activity,
  ChevronLeft,
  ChevronRight,
  FileClock,
  Filter,
  LockKeyhole,
  Search,
} from 'lucide-react'
import { useState, type FormEvent } from 'react'
import { searchAuditLog, type AuditFilters } from '../../api/audit'
import { Button } from '../../components/ui/Button'
import { Card, CardBody, CardHeader } from '../../components/ui/Card'
import { DateField, TextInput } from '../../components/ui/Form'
import { PageHeader } from '../../components/ui/PageHeader'
import { EmptyState, ErrorState, PageLoading } from '../../components/ui/States'
import { formatDateTimeUtc } from '../../lib/format'

export default function AuditLog() {
  const [filters, setFilters] = useState<AuditFilters>({})
  const [request, setRequest] = useState<{ filters: AuditFilters; page: number }>({
    filters: {},
    page: 0,
  })
  const audit = useQuery({
    queryKey: ['audit', request.filters, request.page],
    queryFn: () => searchAuditLog(request.filters, request.page),
    retry: false,
  })

  function applyFilters(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setRequest({ filters, page: 0 })
  }

  const entries = audit.data?.content ?? []
  const totalPages = Math.max(audit.data?.totalPages ?? 0, 1)

  return (
    <div>
      <PageHeader
        description="Search append-only business changes, actors, timestamps and recorded reasons. Authentication events are stored separately."
        eyebrow="Administration"
        meta={
          audit.data && (
            <span className="inline-flex items-center gap-1.5 rounded-full border border-slate-200 bg-white px-2.5 py-0.5 text-xs font-medium text-slate-500">
              <FileClock aria-hidden="true" className="size-3.5 text-slate-400" />
              {audit.data.totalElements.toLocaleString()} audit records
            </span>
          )
        }
        title="Business audit log"
      />

      <p className="mb-4 flex items-start gap-2.5 rounded-xl border border-sky-200 bg-sky-50/70 px-4 py-3 text-[13px] leading-5 text-sky-900">
        <LockKeyhole aria-hidden="true" className="mt-0.5 size-4 shrink-0" />
        <span>
          Business audit records are read-only. Authentication events are stored separately and are
          not shown here.
        </span>
      </p>

      <Card className="mb-5">
        <CardHeader
          description="All dates are interpreted as UTC. Leave a field blank to include every value."
          icon={Filter}
          title="Search filters"
        />
        <CardBody>
          <form
            className="grid gap-3 sm:grid-cols-2 xl:grid-cols-5"
            onSubmit={applyFilters}
          >
            <DateField
              id="audit-from"
              label="From (UTC)"
              onChange={(event) => setFilters({ ...filters, from: event.target.value })}
              value={filters.from ?? ''}
            />
            <DateField
              id="audit-to"
              label="To (UTC)"
              min={filters.from || undefined}
              onChange={(event) => setFilters({ ...filters, to: event.target.value })}
              value={filters.to ?? ''}
            />
            <TextInput
              id="audit-actor"
              label="Actor ID"
              min="1"
              onChange={(event) => setFilters({ ...filters, actorId: event.target.value })}
              placeholder="Any actor"
              type="number"
              value={filters.actorId ?? ''}
            />
            <TextInput
              id="audit-action"
              label="Action"
              maxLength={100}
              onChange={(event) => setFilters({ ...filters, action: event.target.value })}
              placeholder="e.g. ATTENDANCE_CORRECTED"
              value={filters.action ?? ''}
            />
            <TextInput
              id="audit-entity"
              label="Entity type"
              maxLength={80}
              onChange={(event) => setFilters({ ...filters, entityType: event.target.value })}
              placeholder="e.g. ATTENDANCE_SESSION"
              value={filters.entityType ?? ''}
            />
            <div className="flex flex-wrap items-center gap-2 sm:col-span-2 xl:col-span-5">
              <Button icon={Search} type="submit" variant="primary">
                Search audit log
              </Button>
              <Button
                onClick={() => {
                  setFilters({})
                  setRequest({ filters: {}, page: 0 })
                }}
                type="button"
                variant="secondary"
              >
                Clear filters
              </Button>
            </div>
          </form>
        </CardBody>
      </Card>

      {audit.isPending ? (
        <PageLoading label="Loading business audit records…" />
      ) : audit.isError ? (
        <ErrorState
          description="Audit records could not be loaded. Check your connection and try again."
          onRetry={() => void audit.refetch()}
          retryLabel="Retry"
          title="Audit records unavailable"
        />
      ) : entries.length === 0 ? (
        <Card>
          <EmptyState
            description={
              request.filters && Object.keys(request.filters).length > 0
                ? 'Try widening the date range or clearing one of the other filters.'
                : 'Business changes will appear here as they are recorded.'
            }
            icon={Activity}
            title="No audit records match these filters"
          />
        </Card>
      ) : (
        <div className="space-y-3">
          {entries.map((entry) => (
            <Card key={entry.id}>
              <CardBody className="space-y-3">
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <div className="min-w-0">
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="rounded-md bg-brand-50 px-2 py-0.5 font-mono text-[11px] font-semibold uppercase tracking-[0.04em] text-brand-700">
                        {entry.action}
                      </span>
                      <span className="text-[12px] text-slate-500">
                        {entry.entityType} · ID {entry.entityId}
                      </span>
                    </div>
                    <p className="mt-2 text-[12px] text-slate-500">
                      Actor{' '}
                      <span className="font-medium text-slate-700">
                        {entry.actorId ?? 'System'}
                      </span>
                    </p>
                  </div>
                  <time
                    className="whitespace-nowrap text-[11px] font-medium text-slate-500 tabular"
                    dateTime={`${entry.occurredAtUtc}Z`}
                  >
                    {formatDateTimeUtc(entry.occurredAtUtc)}
                  </time>
                </div>

                {entry.reason && (
                  <p className="rounded-lg border border-slate-200 bg-slate-50/70 px-3.5 py-2.5 text-[13px] leading-5 text-slate-700">
                    <span className="font-semibold text-slate-800">Reason:</span> {entry.reason}
                  </p>
                )}

                {(entry.beforeValues || entry.afterValues) && (
                  <div className="grid gap-3 md:grid-cols-2">
                    <ValueBlock label="Before" values={entry.beforeValues} />
                    <ValueBlock label="After" values={entry.afterValues} />
                  </div>
                )}
              </CardBody>
            </Card>
          ))}

          <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-slate-200 bg-white px-4 py-3">
            <p className="text-[12px] text-slate-500">
              Page {audit.data.page + 1} of {totalPages} ·{' '}
              {audit.data.totalElements.toLocaleString()} records
            </p>
            <div className="flex items-center gap-1.5">
              <Button
                aria-label="Previous audit page"
                disabled={audit.data.page <= 0}
                icon={ChevronLeft}
                onClick={() => setRequest({ ...request, page: request.page - 1 })}
                size="sm"
                variant="secondary"
              />
              <Button
                aria-label="Next audit page"
                disabled={audit.data.page + 1 >= audit.data.totalPages}
                icon={ChevronRight}
                onClick={() => setRequest({ ...request, page: request.page + 1 })}
                size="sm"
                variant="secondary"
              />
            </div>
          </div>
        </div>
      )}
    </div>
  )
}

function ValueBlock({ label, values }: { label: string; values: Record<string, unknown> | null }) {
  return (
    <div>
      <p className="mb-1 text-[10px] font-semibold uppercase tracking-[0.08em] text-slate-500">
        {label}
      </p>
      <pre className="overflow-x-auto rounded-lg border border-slate-200 bg-slate-50 p-3 text-xs leading-5 text-slate-700">
        {values ? JSON.stringify(values, null, 2) : '—'}
      </pre>
    </div>
  )
}
