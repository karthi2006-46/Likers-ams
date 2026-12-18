import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  Download,
  FileText,
  Pencil,
  Search,
} from 'lucide-react'
import { useMemo, useState } from 'react'
import { listEmployees } from '../../api/employees'
import {
  adminEditWorkReport,
  listAdminWorkReports,
  type WorkReport,
} from '../../api/workReports'
import { StatusBadge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardBody, CardHeader } from '../../components/ui/Card'
import { DataTable } from '../../components/ui/DataTable'
import { DateField, SelectField, TextInput, TextareaField } from '../../components/ui/Form'
import { Modal } from '../../components/ui/Modal'
import { PageHeader } from '../../components/ui/PageHeader'
import { ErrorState, PageLoading } from '../../components/ui/States'
import { useToast } from '../../components/ui/Toast'
import { saveBlob, toCsv } from '../../lib/download'
import { responseMessage } from '../../lib/errors'
import { formatDateTime, formatShortDate } from '../../lib/format'

export default function AdminWorkReports() {
  const queryClient = useQueryClient()
  const { toast } = useToast()
  const [date, setDate] = useState('')
  const [employeeId, setEmployeeId] = useState('')
  const [editing, setEditing] = useState<WorkReport | null>(null)
  const [summary, setSummary] = useState('')
  const [blockers, setBlockers] = useState('')
  const [reason, setReason] = useState('')
  const [formError, setFormError] = useState<string | null>(null)

  const employees = useQuery({
    queryKey: ['employees', 'active', 'work-report-filter'],
    queryFn: () => listEmployees({ page: 0, size: 200, active: true }),
  })
  const reports = useQuery({
    queryKey: ['work-reports', 'admin', date, employeeId],
    queryFn: () =>
      listAdminWorkReports({
        ...(date ? { date } : {}),
        ...(employeeId ? { employeeId: Number(employeeId) } : {}),
      }),
  })
  const save = useMutation({
    mutationFn: () =>
      adminEditWorkReport(
        editing!.id!,
        {
          summary,
          blockers,
          items: editing!.items.map((item) => ({
            taskDescription: item.taskDescription,
            projectName: item.projectName,
            minutesSpent: item.minutesSpent,
          })),
        },
        reason,
      ),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['work-reports', 'admin'] })
      setEditing(null)
      setReason('')
      setFormError(null)
      toast({ title: 'Work report updated', description: 'The edit and reason are in the audit log.', tone: 'success' })
    },
    onError: (error: unknown) => {
      setFormError(responseMessage(error, 'The work report could not be saved.'))
    },
  })

  const rows = useMemo(() => reports.data?.content ?? [], [reports.data])

  function exportCsv() {
    const csv = toCsv(
      ['Employee', 'Date', 'Status', 'Summary', 'Blockers', 'Tasks', 'Minutes'],
      rows.map((report) => [
        report.employeeName ?? `#${report.employeeId}`,
        report.reportDate,
        report.status,
        report.summary ?? '',
        report.blockers ?? '',
        report.items.length,
        report.items.reduce((total, item) => total + item.minutesSpent, 0),
      ]),
    )
    saveBlob(new Blob([csv], { type: 'text/csv;charset=utf-8' }), `work-reports-${date || 'all'}.csv`)
  }

  if (reports.isPending) return <PageLoading label="Loading work reports…" />

  if (reports.isError) {
    return (
      <div>
        <PageHeader
          description="Every employee’s daily report, with audited admin edits."
          eyebrow="Administration"
          title="Work reports"
        />
        <ErrorState
          description="Work reports could not be loaded. Check your connection and try again."
          onRetry={() => void reports.refetch()}
          title="Work reports unavailable"
        />
      </div>
    )
  }

  return (
    <div>
      <PageHeader
        actions={
          <Button
            disabled={rows.length === 0}
            icon={Download}
            onClick={exportCsv}
            variant="secondary"
          >
            Export CSV
          </Button>
        }
        description="Filter employee reports, review submitted content and edit locked reports with a mandatory reason."
        eyebrow="Administration"
        title="Work reports"
      />

      <Card>
        <CardHeader
          description="Filters apply on the server. CSV exports exactly the visible rows."
          icon={Search}
          title="Filters"
        />
        <CardBody className="grid gap-3 sm:grid-cols-2">
          <DateField
            id="work-report-date"
            label="Report date"
            onChange={(event) => setDate(event.target.value)}
            value={date}
          />
          <SelectField
            id="work-report-employee"
            label="Employee"
            onChange={(event) => setEmployeeId(event.target.value)}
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

      <Card className="mt-5">
        <CardHeader
          description={`${rows.length} report${rows.length === 1 ? '' : 's'} in this view.`}
          icon={FileText}
          title="Reports"
        />
        <CardBody>
          <DataTable
            caption="Employee work reports"
            columns={[
              {
                id: 'employee',
                header: 'Employee',
                cell: (report: WorkReport) => (
                  <div>
                    <p className="text-[13px] font-semibold text-ink">
                      {report.employeeName ?? `Employee #${report.employeeId}`}
                    </p>
                    <p className="text-[11px] text-slate-500">
                      {formatShortDate(report.reportDate)}
                    </p>
                  </div>
                ),
              },
              {
                id: 'status',
                header: 'Status',
                cell: (report: WorkReport) => <StatusBadge status={report.status} />,
              },
              {
                id: 'summary',
                header: 'Summary',
                cell: (report: WorkReport) => (
                  <p className="line-clamp-2 max-w-md text-[12px] leading-5 text-slate-600">
                    {report.summary || 'No summary.'}
                  </p>
                ),
              },
              {
                id: 'tasks',
                header: 'Tasks',
                cell: (report: WorkReport) => (
                  <span className="text-[12px] text-slate-600 tabular">
                    {report.items.length} · {report.items.reduce((total, item) => total + item.minutesSpent, 0)} min
                  </span>
                ),
              },
              {
                id: 'updated',
                header: 'Updated',
                cell: (report: WorkReport) => (
                  <span className="whitespace-nowrap text-[11px] text-slate-500">
                    {report.updatedAtUtc ? formatDateTime(report.updatedAtUtc) : '—'}
                  </span>
                ),
              },
              {
                id: 'actions',
                header: <span className="sr-only">Actions</span>,
                className: 'text-right',
                headerClassName: 'text-right',
                cell: (report: WorkReport) => (
                  <Button
                    disabled={report.id == null}
                    icon={Pencil}
                    onClick={() => {
                      setEditing(report)
                      setSummary(report.summary ?? '')
                      setBlockers(report.blockers ?? '')
                      setReason('')
                      setFormError(null)
                    }}
                    size="sm"
                    variant="ghost"
                  >
                    Edit
                  </Button>
                ),
              },
            ]}
            data={rows}
            emptyDescription="No work report matches the current filters."
            emptyIcon={FileText}
            emptyTitle="No reports"
            getRowKey={(report) => report.id ?? `${report.employeeId}-${report.reportDate}`}
            minWidthClassName="min-w-[900px]"
          />
        </CardBody>
      </Card>

      <Modal
        description={
          editing
            ? `${editing.employeeName ?? `Employee #${editing.employeeId}`} · ${editing.reportDate}`
            : undefined
        }
        footer={
          <>
            <Button onClick={() => setEditing(null)} variant="secondary">
              Close
            </Button>
            <Button
              disabled={!reason.trim()}
              isLoading={save.isPending}
              onClick={() => {
                if (!reason.trim()) {
                  setFormError('A reason is required for an admin edit.')
                  return
                }
                save.mutate()
              }}
              variant="primary"
            >
              Save with reason
            </Button>
          </>
        }
        onClose={() => setEditing(null)}
        open={editing !== null}
        size="lg"
        title="Edit work report"
      >
        {editing && (
          <div className="space-y-4">
            <p className="rounded-lg border border-amber-200 bg-amber-50 px-3.5 py-2.5 text-[12px] leading-5 text-amber-800">
              Admin edits bypass the employee lock. The before/after values and your reason are
              audited, and the employee is notified.
            </p>
            <TextareaField
              id="admin-work-summary"
              label="Summary"
              onChange={(event) => setSummary(event.target.value)}
              value={summary}
            />
            <TextareaField
              id="admin-work-blockers"
              label="Blockers"
              onChange={(event) => setBlockers(event.target.value)}
              value={blockers}
            />
            <div className="rounded-xl border border-slate-200 p-3">
              <p className="text-[12px] font-semibold text-slate-700">Tasks</p>
              <ul className="mt-1.5 space-y-1 text-[12px] text-slate-600">
                {editing.items.map((item, index) => (
                  <li className="flex justify-between gap-3" key={item.id ?? index}>
                    <span>
                      {item.taskDescription}
                      {item.projectName ? ` · ${item.projectName}` : ''}
                    </span>
                    <span className="tabular">{item.minutesSpent} min</span>
                  </li>
                ))}
                {editing.items.length === 0 && <li>No tasks recorded.</li>}
              </ul>
            </div>
            <TextInput
              id="admin-work-reason"
              label="Reason"
              onChange={(event) => setReason(event.target.value)}
              required
              value={reason}
            />
            {formError && (
              <p className="rounded-lg border border-red-200 bg-red-50 px-3.5 py-2.5 text-sm text-red-700" role="alert">
                {formError}
              </p>
            )}
          </div>
        )}
      </Modal>
    </div>
  )
}
