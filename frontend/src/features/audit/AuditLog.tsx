import { useQuery } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { searchAuditLog, type AuditFilters } from '../../api/audit'

const fieldClass = 'mt-1.5 min-h-10 w-full rounded-lg border border-border bg-white px-3 text-sm text-slate-900 outline-none focus:border-primary focus:ring-2 focus:ring-indigo-100'

function formatTimestamp(value: string): string {
  return `${new Date(`${value}Z`).toLocaleString(undefined, { timeZone: 'UTC' })} UTC`
}

export default function AuditLog() {
  const [filters, setFilters] = useState<AuditFilters>({})
  const [request, setRequest] = useState<{ filters: AuditFilters; page: number }>({ filters: {}, page: 0 })
  const audit = useQuery({
    queryKey: ['audit', request.filters, request.page],
    queryFn: () => searchAuditLog(request.filters, request.page),
    retry: false,
  })

  function applyFilters(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setRequest({ filters, page: 0 })
  }

  return (
    <div>
      <header className="mb-6">
        <p className="text-xs font-semibold uppercase tracking-[0.16em] text-primary">Administration</p>
        <h1 className="mt-1 text-2xl font-bold tracking-tight text-slate-950">Business audit log</h1>
        <p className="mt-2 text-sm text-muted">Search append-only business changes, actors, timestamps, and reasons.</p>
      </header>

      <form className="mb-6 grid gap-3 rounded-xl border border-border bg-slate-50 p-4 sm:grid-cols-2 xl:grid-cols-5" onSubmit={applyFilters}>
        <label className="block text-sm font-medium">
          From (UTC)
          <input className={fieldClass} onChange={(event) => setFilters({ ...filters, from: event.target.value })} type="date" value={filters.from ?? ''} />
        </label>
        <label className="block text-sm font-medium">
          To (UTC)
          <input className={fieldClass} onChange={(event) => setFilters({ ...filters, to: event.target.value })} type="date" value={filters.to ?? ''} />
        </label>
        <label className="block text-sm font-medium">
          Actor ID
          <input className={fieldClass} min="1" onChange={(event) => setFilters({ ...filters, actorId: event.target.value })} type="number" value={filters.actorId ?? ''} />
        </label>
        <label className="block text-sm font-medium">
          Action
          <input className={fieldClass} maxLength={100} onChange={(event) => setFilters({ ...filters, action: event.target.value })} value={filters.action ?? ''} />
        </label>
        <label className="block text-sm font-medium">
          Entity type
          <input className={fieldClass} maxLength={80} onChange={(event) => setFilters({ ...filters, entityType: event.target.value })} value={filters.entityType ?? ''} />
        </label>
        <div className="sm:col-span-2 xl:col-span-5">
          <button className="min-h-10 rounded-lg bg-primary px-4 text-sm font-semibold text-white hover:bg-indigo-700" type="submit">Search audit log</button>
        </div>
      </form>

      <p className="mb-4 rounded-lg border border-indigo-100 bg-indigo-50 px-4 py-3 text-sm text-indigo-900">
        Business audit records are read-only. Authentication events are stored separately and are not shown here.
      </p>

      {audit.isPending ? (
        <p className="py-10 text-center text-sm text-muted" role="status">Loading business audit records…</p>
      ) : audit.isError ? (
        <div className="rounded-xl border border-rose-200 bg-rose-50 p-5 text-sm text-rose-800" role="alert">
          <p>Audit records could not be loaded.</p>
          <button className="mt-3 min-h-10 rounded-lg border border-rose-300 px-4 font-semibold" onClick={() => void audit.refetch()} type="button">Retry</button>
        </div>
      ) : audit.data ? (
        <>
          <p className="mb-3 text-sm text-muted">{audit.data.totalElements.toLocaleString()} records</p>
          {audit.data.content.length === 0 ? (
            <p className="rounded-xl border border-border px-4 py-10 text-center text-sm text-muted">No audit records match these filters.</p>
          ) : (
            <div className="space-y-3">
              {audit.data.content.map((entry) => (
                <article className="rounded-xl border border-border p-4" key={entry.id}>
                  <div className="flex flex-wrap items-start justify-between gap-3">
                    <div>
                      <p className="font-semibold text-slate-950">{entry.action}</p>
                      <p className="mt-1 text-sm text-muted">{entry.entityType} · {entry.entityId} · Actor {entry.actorId ?? 'System'}</p>
                    </div>
                    <time className="text-xs text-muted" dateTime={`${entry.occurredAtUtc}Z`}>{formatTimestamp(entry.occurredAtUtc)}</time>
                  </div>
                  {entry.reason && <p className="mt-3 text-sm text-slate-700"><span className="font-semibold">Reason:</span> {entry.reason}</p>}
                  {(entry.beforeValues || entry.afterValues) && (
                    <details className="mt-3">
                      <summary className="cursor-pointer text-sm font-semibold text-primary">View changed values</summary>
                      <div className="mt-3 grid gap-3 md:grid-cols-2">
                        <ValueBlock label="Before" values={entry.beforeValues} />
                        <ValueBlock label="After" values={entry.afterValues} />
                      </div>
                    </details>
                  )}
                </article>
              ))}
            </div>
          )}
          <div className="mt-5 flex items-center justify-between">
            <button
              className="min-h-10 rounded-lg border border-border px-4 text-sm font-semibold disabled:cursor-not-allowed disabled:opacity-50"
              disabled={audit.data.page <= 0}
              onClick={() => setRequest({ ...request, page: request.page - 1 })}
              type="button"
            >
              Previous
            </button>
            <span className="text-sm text-muted">Page {audit.data.page + 1} of {Math.max(audit.data.totalPages, 1)}</span>
            <button
              className="min-h-10 rounded-lg border border-border px-4 text-sm font-semibold disabled:cursor-not-allowed disabled:opacity-50"
              disabled={audit.data.page + 1 >= audit.data.totalPages}
              onClick={() => setRequest({ ...request, page: request.page + 1 })}
              type="button"
            >
              Next
            </button>
          </div>
        </>
      ) : null}
    </div>
  )
}

function ValueBlock({ label, values }: { label: string; values: Record<string, unknown> | null }) {
  return (
    <div>
      <p className="mb-1 text-xs font-semibold uppercase tracking-wide text-muted">{label}</p>
      <pre className="overflow-x-auto rounded-lg bg-slate-50 p-3 text-xs text-slate-700">{values ? JSON.stringify(values, null, 2) : '—'}</pre>
    </div>
  )
}
