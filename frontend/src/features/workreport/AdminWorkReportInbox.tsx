import { useQuery } from '@tanstack/react-query'
import { Inbox } from 'lucide-react'
import { useState } from 'react'
import {
  getAdminWorkReportHistoryDetail,
  listAdminWorkReportHistory,
  listMissingAdminWorkReportHistory,
} from '../../api/adminWorkReportHistory'
import { listEmployees } from '../../api/employees'
import type { WorkReportPeriod } from '../../api/workReports'
import { Button } from '../../components/ui/Button'
import { Card, CardBody, CardHeader } from '../../components/ui/Card'
import { SelectField } from '../../components/ui/Form'
import { Modal } from '../../components/ui/Modal'
import { PageHeader } from '../../components/ui/PageHeader'
import { Pagination } from '../../components/ui/Pagination'
import { PeriodFilter } from '../../components/ui/PeriodFilter'
import { EmptyState, ErrorState, PageLoading } from '../../components/ui/States'
import { TabPanel, Tabs } from '../../components/ui/Tabs'

const STATUS_PILL: Record<string, { label: string; className: string }> = {
  COMPLETED: { label: 'Completed', className: 'bg-emerald-50 text-emerald-800 border-emerald-200' },
  IN_PROGRESS: { label: 'In progress', className: 'bg-blue-50 text-blue-800 border-blue-200' },
  NOT_STARTED: { label: 'Not started', className: 'bg-slate-100 text-slate-700 border-slate-200' },
  BLOCKED: { label: 'Blocked', className: 'bg-red-50 text-red-800 border-red-200' },
}

function formatMinutes(minutes: number): string {
  const safe = Number.isFinite(minutes) ? Math.max(0, Math.floor(minutes)) : 0
  return `${Math.floor(safe / 60)}h ${String(safe % 60).padStart(2, '0')}m`
}

function StatusPill({ status }: { status: string | null }) {
  const pill = STATUS_PILL[status ?? ''] ?? STATUS_PILL.NOT_STARTED
  return (
    <span
      className={`inline-flex rounded-full border px-2.5 py-0.5 text-xs font-semibold ${pill.className}`}
    >
      {pill.label}
    </span>
  )
}

function SummaryStrip({
  summary,
}: {
  summary: {
    totalReports: number
    distinctEmployees: number
    completed: number
    inProgress: number
    notStarted: number
    blocked: number
  } | undefined
}) {
  const items = [
    { label: 'Reports', value: summary?.totalReports ?? 0 },
    { label: 'Employees', value: summary?.distinctEmployees ?? 0 },
    { label: 'Completed', value: summary?.completed ?? 0 },
    { label: 'In progress', value: summary?.inProgress ?? 0 },
    { label: 'Not started', value: summary?.notStarted ?? 0 },
    { label: 'Blocked', value: summary?.blocked ?? 0 },
  ]
  return (
    <dl className="mb-5 grid grid-cols-2 gap-3 sm:grid-cols-3 xl:grid-cols-6">
      {items.map((item) => (
        <div className="rounded-xl border border-slate-200 bg-white px-4 py-3 shadow-card" key={item.label}>
          <dt className="text-[11px] font-semibold uppercase tracking-wider text-muted">{item.label}</dt>
          <dd className="mt-1 text-xl font-semibold tabular text-ink">{item.value}</dd>
        </div>
      ))}
    </dl>
  )
}

function DetailsDialog({ reportId, onClose }: { reportId: number; onClose: () => void }) {
  const detail = useQuery({
    queryKey: ['admin-work-report-inbox', 'detail', reportId],
    queryFn: () => getAdminWorkReportHistoryDetail(reportId),
    retry: false,
  })

  if (detail.isPending) {
    return (
      <Modal onClose={onClose} open title="Stored work report">
        <PageLoading label="Loading report details…" />
      </Modal>
    )
  }

  if (detail.isError) {
    const is404 = (detail.error as { response?: { status?: number } })?.response?.status === 404
    return (
      <Modal
        footer={<Button onClick={onClose} variant="secondary">Close</Button>}
        onClose={onClose}
        open
        title="Stored work report"
      >
        <ErrorState
          description={is404
            ? 'This report is not available in the stored history.'
            : 'Check your connection and try again.'}
          onRetry={is404 ? undefined : () => void detail.refetch()}
          title={is404 ? 'Report not found' : 'Report could not be loaded'}
        />
      </Modal>
    )
  }

  const report = detail.data
  if (!report) return null
  const att = report.attendance
  const employeeName = report.employee
    ? `${report.employee.firstName} ${report.employee.lastName}`.trim()
    : `Employee #${report.id}`

  return (
    <Modal
      description={`Report date: ${report.reportDate} · Sent: ${report.sentAtCompanyTime}`}
      footer={<Button onClick={onClose} variant="secondary">Close</Button>}
      onClose={onClose}
      open
      size="xl"
      title="Stored work report"
    >
      <div className="space-y-6 text-sm text-ink">
        <section className="rounded-lg border border-slate-200 bg-slate-50 p-3">
          <h3 className="text-xs font-bold uppercase tracking-wider text-brand-600">Employee</h3>
          <p className="mt-1.5 font-semibold">{employeeName}</p>
          <p className="text-xs text-muted">
            {report.employee?.employeeCode ?? '—'}
            {report.employee?.department ? ` · ${report.employee.department}` : ''}
            {report.employee?.designation ? ` · ${report.employee.designation}` : ''}
          </p>
        </section>

        <section>
          <h3 className="text-xs font-bold uppercase tracking-wider text-brand-600">Summary</h3>
          <p className="mt-2 whitespace-pre-wrap rounded-lg border-l-[3px] border-brand-600 bg-slate-50 p-3">
            {report.summary}
          </p>
        </section>

        <section>
          <h3 className="text-xs font-bold uppercase tracking-wider text-brand-600">Report items</h3>
          {report.items.length === 0 ? (
            <p className="mt-2 text-muted">No items reported.</p>
          ) : (
            <div className="mt-2 divide-y divide-slate-100 rounded-lg border border-slate-200">
              {report.items.map((item, index) => (
                <div className="p-3" key={index}>
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <span className="font-semibold">{item.title || 'Untitled item'}</span>
                    <StatusPill status={item.status} />
                  </div>
                  <p className="mt-1 text-xs text-muted">
                    {formatMinutes(item.minutes)}
                    {item.project ? ` · ${item.project}` : ''}
                    {item.priority ? ` · ${item.priority}` : ''}
                    {item.systemStatus ? ` · System: ${item.systemStatus}` : ''}
                  </p>
                  {item.note && <p className="mt-1 whitespace-pre-wrap text-ink">{item.note}</p>}
                </div>
              ))}
            </div>
          )}
        </section>

        <section>
          <h3 className="text-xs font-bold uppercase tracking-wider text-brand-600">
            Tomorrow&apos;s plan / follow-up
          </h3>
          <p className="mt-2 whitespace-pre-wrap rounded-lg border-l-[3px] border-brand-600 bg-slate-50 p-3">
            {report.tomorrowPlan || 'None.'}
          </p>
        </section>

        <section>
          <h3 className="text-xs font-bold uppercase tracking-wider text-brand-600">
            Attendance totals as stored (company timezone)
          </h3>
          {!att.recorded ? (
            <p className="mt-2 text-muted">No attendance recorded</p>
          ) : (
            <div className="mt-2 grid gap-3 rounded-lg bg-slate-50 p-3 sm:grid-cols-2">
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
      </div>
    </Modal>
  )
}

export default function AdminWorkReportInbox() {
  const [period, setPeriod] = useState<WorkReportPeriod>('DAILY')
  const [date, setDate] = useState('')
  const [employeeId, setEmployeeId] = useState('')
  const [page, setPage] = useState(0)
  const [tab, setTab] = useState('reports')
  const [selectedId, setSelectedId] = useState<number | null>(null)

  const employees = useQuery({
    queryKey: ['employees', 'admin-work-report-inbox'],
    queryFn: () => listEmployees({ page: 0, size: 100 }),
  })

  const reports = useQuery({
    queryKey: ['admin-work-report-inbox', 'list', period, date, employeeId, page],
    queryFn: () => listAdminWorkReportHistory({
      period,
      ...(date ? { date } : {}),
      ...(employeeId ? { employeeId: Number(employeeId) } : {}),
      page,
      size: 20,
    }),
    enabled: tab === 'reports',
  })

  const missing = useQuery({
    queryKey: ['admin-work-report-inbox', 'missing', date],
    queryFn: () => listMissingAdminWorkReportHistory(date || undefined),
    enabled: tab === 'missing',
  })

  return (
    <div>
      <PageHeader
        description="Read-only view of work reports employees have sent and stored. No edits, reminders or resends."
        eyebrow="Administration"
        title="Work Report Inbox"
      />

      <Card>
        <CardHeader description="Filters apply on the server." icon={Inbox} title="Filters" />
        <CardBody className="space-y-4">
          <PeriodFilter
            date={date}
            idPrefix="work-report-inbox"
            includeYearly
            onDateChange={(value) => { setDate(value); setPage(0) }}
            onPeriodChange={(value) => { setPeriod(value); setPage(0) }}
            period={period}
          />
          <SelectField
            className="max-w-sm"
            containerClassName="max-w-sm"
            id="work-report-inbox-employee"
            label="Employee"
            onChange={(event) => { setEmployeeId(event.target.value); setPage(0) }}
            value={employeeId}
          >
            <option value="">All employees</option>
            {(employees.data?.content ?? []).map((employee) => (
              <option key={employee.id} value={employee.id}>
                {employee.employeeCode} — {employee.firstName} {employee.lastName}
              </option>
            ))}
          </SelectField>
        </CardBody>
      </Card>

      <Tabs
        ariaLabel="Work report inbox views"
        className="mt-6"
        onChange={setTab}
        tabs={[
          { id: 'reports', label: 'Reports' },
          { id: 'missing', label: 'Not submitted' },
        ]}
        value={tab}
      />

      <TabPanel id={tab}>
        {tab === 'reports' ? (
          <>
            <SummaryStrip summary={reports.data?.summary} />
            {reports.isPending ? (
              <PageLoading label="Loading work report inbox…" />
            ) : reports.isError ? (
              <ErrorState
                description="Work report history could not be loaded. Check your connection and try again."
                onRetry={() => void reports.refetch()}
                title="Work Report Inbox unavailable"
              />
            ) : reports.data?.content.length === 0 ? (
              <Card>
                <CardBody>
                  <EmptyState
                    description="Try a different period, date or employee."
                    title="No reports in this period"
                  />
                </CardBody>
              </Card>
            ) : (
              <Card>
                <CardBody>
                  <div className="overflow-x-auto">
                    <table className="w-full text-left text-sm">
                      <thead>
                        <tr className="border-b border-slate-200 text-xs uppercase tracking-wider text-muted">
                          <th className="px-3 py-2.5">Employee</th>
                          <th className="px-3 py-2.5">Report date</th>
                          <th className="px-3 py-2.5">Items</th>
                          <th className="px-3 py-2.5">Completed</th>
                          <th className="px-3 py-2.5">In progress</th>
                          <th className="px-3 py-2.5">Not started</th>
                          <th className="px-3 py-2.5">Blocked</th>
                          <th className="px-3 py-2.5">Plan</th>
                          <th className="px-3 py-2.5">Sent</th>
                          <th className="px-3 py-2.5 text-right"><span className="sr-only">View</span></th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-slate-100">
                        {reports.data?.content.map((entry) => (
                          <tr key={entry.id}>
                            <td className="px-3 py-3">
                              <p className="font-semibold text-ink">
                                {entry.employeeName ?? `Employee #${entry.id}`}
                              </p>
                              <p className="text-[11px] text-muted">
                                {entry.employeeCode ?? '—'}
                                {entry.department ? ` · ${entry.department}` : ''}
                              </p>
                            </td>
                            <td className="whitespace-nowrap px-3 py-3 text-ink">{entry.reportDate}</td>
                            <td className="px-3 py-3 tabular text-ink">{entry.itemCount}</td>
                            <td className="px-3 py-3 tabular text-ink">{entry.completedCount}</td>
                            <td className="px-3 py-3 tabular text-ink">{entry.inProgressCount}</td>
                            <td className="px-3 py-3 tabular text-ink">{entry.notStartedCount}</td>
                            <td className="px-3 py-3 tabular text-ink">{entry.blockedCount}</td>
                            <td className="px-3 py-3 text-ink">{entry.tomorrowPlanPresent ? 'Yes' : 'No'}</td>
                            <td className="whitespace-nowrap px-3 py-3 text-xs text-muted">
                              {entry.sentAtCompanyTime}
                            </td>
                            <td className="px-3 py-3 text-right">
                              <Button
                                onClick={() => setSelectedId(entry.id)}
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
                  {reports.data && reports.data.totalPages > 1 && (
                    <div className="mt-4">
                      <Pagination
                        onPageChange={setPage}
                        page={page}
                        pageSize={reports.data.size}
                        totalElements={reports.data.totalElements}
                        totalPages={reports.data.totalPages}
                      />
                    </div>
                  )}
                </CardBody>
              </Card>
            )}
          </>
        ) : (
          <Card>
            <CardHeader
              description="Active employees expected to work that day with no stored report. Leave, holidays, weekly offs and inactive accounts are excluded."
              title="Not submitted"
            />
            <CardBody>
              {missing.isPending ? (
                <PageLoading label="Loading employees without a report…" />
              ) : missing.isError ? (
                <ErrorState
                  description="The not-submitted list could not be loaded. Check your connection and try again."
                  onRetry={() => void missing.refetch()}
                  title="Not-submitted list unavailable"
                />
              ) : missing.data?.content.length === 0 ? (
                <EmptyState
                  description="No active working employees are missing a report for this day."
                  title="No employees missing a report"
                />
              ) : (
                <div className="overflow-x-auto">
                  <table className="w-full text-left text-sm">
                    <thead>
                      <tr className="border-b border-slate-200 text-xs uppercase tracking-wider text-muted">
                        <th className="px-3 py-2.5">Name</th>
                        <th className="px-3 py-2.5">Code</th>
                        <th className="px-3 py-2.5">Department</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-slate-100">
                      {missing.data?.content.map((entry) => (
                        <tr key={entry.employeeId}>
                          <td className="px-3 py-3 font-semibold text-ink">{entry.employeeName}</td>
                          <td className="px-3 py-3 text-ink">{entry.employeeCode}</td>
                          <td className="px-3 py-3 text-muted">{entry.department || '—'}</td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </CardBody>
          </Card>
        )}
      </TabPanel>

      {selectedId !== null && (
        <DetailsDialog onClose={() => setSelectedId(null)} reportId={selectedId} />
      )}
    </div>
  )
}
