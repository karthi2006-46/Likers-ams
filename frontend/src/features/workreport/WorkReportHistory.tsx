import { useQuery } from '@tanstack/react-query'
import { ArrowLeft } from 'lucide-react'
import { useState } from 'react'
import {
  getWorkReportHistory,
  getWorkReportHistoryDetail,
  type WorkReportPeriod,
} from '../../api/workReports'
import { Button } from '../../components/ui/Button'
import { Card, CardBody, CardHeader } from '../../components/ui/Card'
import { Pagination } from '../../components/ui/Pagination'
import { PeriodFilter } from '../../components/ui/PeriodFilter'
import { EmptyState, ErrorState, PageLoading } from '../../components/ui/States'
import { formatDateTime } from '../../lib/format'

const STATUS_PILL: Record<string, { label: string; className: string }> = {
  COMPLETED: {
    label: 'Completed',
    className: 'bg-emerald-50 text-emerald-800 border-emerald-200',
  },
  IN_PROGRESS: {
    label: 'In progress',
    className: 'bg-blue-50 text-blue-800 border-blue-200',
  },
  NOT_STARTED: {
    label: 'Not started',
    className: 'bg-slate-100 text-slate-700 border-slate-200',
  },
  BLOCKED: {
    label: 'Blocked',
    className: 'bg-red-50 text-red-800 border-red-200',
  },
}

function formatMinutes(minutes: number): string {
  const safe = Math.max(0, minutes)
  return `${Math.floor(safe / 60)}h ${String(safe % 60).padStart(2, '0')}m`
}

function StatusPill({ status }: { status: string }) {
  const pill = STATUS_PILL[status] ?? STATUS_PILL.NOT_STARTED
  return (
    <span
      className={`inline-flex rounded-full border px-2.5 py-0.5 text-xs font-semibold ${pill.className}`}
    >
      {pill.label}
    </span>
  )
}

function DetailView({ reportId, onBack }: { reportId: number; onBack: () => void }) {
  const detail = useQuery({
    queryKey: ['employee-work-report', 'history-detail', reportId],
    queryFn: () => getWorkReportHistoryDetail(reportId),
    retry: false,
  })

  if (detail.isLoading) return <PageLoading label="Loading report details…" />
  if (detail.isError) {
    const is404 = (detail.error as { response?: { status?: number } })?.response?.status === 404
    return (
      <ErrorState
        title={is404 ? 'Report not found' : 'Report could not be loaded'}
        description={is404
          ? 'This report is not available in your history.'
          : 'Check your connection and try again.'}
        onRetry={is404 ? undefined : () => void detail.refetch()}
      />
    )
  }

  const report = detail.data
  if (!report) return null
  const att = report.attendance

  return (
    <div className="space-y-5">
      <Button onClick={onBack} size="sm" type="button" variant="secondary">
        <ArrowLeft aria-hidden="true" className="size-4" />
        Back to history
      </Button>
      <Card>
        <CardHeader
          description={`Report date: ${report.reportDate} · Sent: ${formatDateTime(report.sentAtUtc)}`}
          title="Sent work report"
        />
        <CardBody>
          <div className="space-y-6">
            <section>
              <h3 className="text-xs font-bold uppercase tracking-wider text-brand-600">Summary</h3>
              <p className="mt-2 whitespace-pre-wrap rounded-lg border-l-[3px] border-brand-600 bg-slate-50 p-3 text-sm text-ink">
                {report.summary}
              </p>
            </section>

            <section>
              <h3 className="text-xs font-bold uppercase tracking-wider text-brand-600">
                Attendance sent
              </h3>
              {!att.recorded ? (
                <p className="mt-2 text-sm text-muted">No attendance recorded</p>
              ) : (
                <div className="mt-2 grid gap-3 rounded-lg bg-slate-50 p-3 text-sm sm:grid-cols-2">
                  <p><span className="text-muted">Schedule: </span>{att.scheduleLabel || '—'}</p>
                  <p><span className="text-muted">First sign-in: </span>{att.firstSignIn || '—'}</p>
                  <p><span className="text-muted">Last sign-out: </span>{att.lastSignOut || '—'}</p>
                  <p><span className="text-muted">Total login: </span>{att.loginTime || '—'}</p>
                  <p><span className="text-muted">Total break: </span>{att.breakTime || '—'}</p>
                  <p><span className="text-muted">Net work: </span>{att.netWorkTime || '—'}</p>
                  <p><span className="text-muted">Late by: </span>{att.lateBy || '—'}</p>
                  <p><span className="text-muted">Overtime: </span>{att.overtime || '—'}</p>
                  {att.sessions.length > 0 && (
                    <p className="sm:col-span-2">
                      <span className="text-muted">Sessions: </span>{att.sessions.join(', ')}
                    </p>
                  )}
                </div>
              )}
            </section>

            <section>
              <h3 className="text-xs font-bold uppercase tracking-wider text-brand-600">
                Report items
              </h3>
              {report.items.length === 0 ? (
                <p className="mt-2 text-sm text-muted">No items reported.</p>
              ) : (
                <div className="mt-2 divide-y divide-slate-100 rounded-lg border border-slate-200">
                  {report.items.map((item, index) => (
                    <div className="p-3 text-sm" key={index}>
                      <div className="flex flex-wrap items-center justify-between gap-2">
                        <span className="font-semibold text-ink">{item.title}</span>
                        <StatusPill status={item.status} />
                      </div>
                      <p className="mt-1 text-xs text-muted">
                        {formatMinutes(item.minutes)}
                        {item.project ? ` · ${item.project}` : ''}
                        {item.priority ? ` · ${item.priority}` : ''}
                        {item.systemStatus ? ` · System: ${item.systemStatus}` : ''}
                      </p>
                      {item.note && <p className="mt-1 text-sm text-ink">{item.note}</p>}
                    </div>
                  ))}
                </div>
              )}
            </section>

            <section>
              <h3 className="text-xs font-bold uppercase tracking-wider text-brand-600">
                Tomorrow's plan / follow-up
              </h3>
              <p className="mt-2 whitespace-pre-wrap rounded-lg border-l-[3px] border-brand-600 bg-slate-50 p-3 text-sm text-ink">
                {report.tomorrowPlan || 'None.'}
              </p>
            </section>
          </div>
        </CardBody>
      </Card>
    </div>
  )
}

function HistoryList({ onSelect }: { onSelect: (id: number) => void }) {
  const [period, setPeriod] = useState<WorkReportPeriod>('DAILY')
  const [date, setDate] = useState(() => new Date().toLocaleDateString('en-CA'))
  const [page, setPage] = useState(0)

  const history = useQuery({
    queryKey: ['employee-work-report', 'history', period, date, page],
    queryFn: () => getWorkReportHistory(period, date, page),
  })

  return (
    <div className="space-y-5">
      <Card>
        <CardHeader
          description="Read-only copies of work reports you have sent."
          title="History"
        />
        <CardBody>
          <PeriodFilter
            date={date}
            idPrefix="work-report-history"
            includeYearly
            onDateChange={(value) => { setDate(value); setPage(0) }}
            onPeriodChange={(value) => { setPeriod(value); setPage(0) }}
            period={period}
          />
        </CardBody>
      </Card>

      {history.isLoading ? (
        <PageLoading label="Loading work report history…" />
      ) : history.isError ? (
        <ErrorState
          title="History could not be loaded"
          description="Check your connection and try again."
          onRetry={() => void history.refetch()}
        />
      ) : history.data?.content.length === 0 ? (
        <EmptyState title="No reports in this period" description="Send a report to see it here." />
      ) : (
        <Card>
          <CardBody>
            <div className="overflow-x-auto">
              <table className="w-full text-left text-sm">
                <thead>
                  <tr className="border-b border-slate-200 text-xs uppercase tracking-wider text-muted">
                    <th className="px-3 py-2.5">Date</th>
                    <th className="px-3 py-2.5">Items</th>
                    <th className="px-3 py-2.5">Completed</th>
                    <th className="px-3 py-2.5">Sent</th>
                    <th className="px-3 py-2.5"><span className="sr-only">View</span></th>
                  </tr>
                </thead>
                <tbody className="divide-y divide-slate-100">
                  {history.data?.content.map((entry) => (
                    <tr key={entry.id}>
                      <td className="px-3 py-3 font-medium text-ink">{entry.reportDate}</td>
                      <td className="px-3 py-3 text-ink">{entry.itemCount}</td>
                      <td className="px-3 py-3 text-ink">{entry.completedCount}</td>
                      <td className="px-3 py-3 text-muted">{formatDateTime(entry.sentAtUtc)}</td>
                      <td className="px-3 py-3 text-right">
                        <Button
                          onClick={() => onSelect(entry.id)}
                          size="sm"
                          type="button"
                          variant="secondary"
                        >
                          View
                        </Button>
                      </td>
                    </tr>
                  ))}
                </tbody>
              </table>
            </div>
            {history.data && history.data.totalPages > 1 && (
              <div className="mt-4">
                <Pagination
                  onPageChange={setPage}
                  page={page}
                  pageSize={history.data.size}
                  totalElements={history.data.totalElements}
                  totalPages={history.data.totalPages}
                />
              </div>
            )}
          </CardBody>
        </Card>
      )}
    </div>
  )
}

export default function WorkReportHistory() {
  const [selectedId, setSelectedId] = useState<number | null>(null)
  return selectedId === null
    ? <HistoryList onSelect={setSelectedId} />
    : <DetailView onBack={() => setSelectedId(null)} reportId={selectedId} />
}
