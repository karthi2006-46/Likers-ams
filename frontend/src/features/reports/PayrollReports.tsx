import { useMutation, useQuery } from '@tanstack/react-query'
import {
  CalendarRange,
  Download,
  FileBarChart,
  FileSpreadsheet,
  FileText,
  Users,
} from 'lucide-react'
import { useMemo, useState } from 'react'
import { listEmployees } from '../../api/employees'
import {
  downloadPayrollReport,
  downloadPerformanceReport,
  type AttendanceReportPeriod,
  type ReportFormat,
} from '../../api/reports'
import { Badge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardBody, CardHeader } from '../../components/ui/Card'
import { CheckboxField, DateField, SelectField } from '../../components/ui/Form'
import { PageHeader } from '../../components/ui/PageHeader'
import { EmptyState, ErrorState, PageLoading } from '../../components/ui/States'
import { useToast } from '../../components/ui/Toast'
import { saveBlob } from '../../lib/download'
import { responseMessage } from '../../lib/errors'
import { formatDateRange, todayInputValue } from '../../lib/format'

const periods: Array<{ id: AttendanceReportPeriod; label: string }> = [
  { id: 'DAILY', label: 'Day' },
  { id: 'WEEKLY', label: 'Week' },
  { id: 'MONTHLY', label: 'Month' },
]

function firstOfMonth(): string {
  return `${todayInputValue().slice(0, 7)}-01`
}

export default function PayrollReports() {
  const { toast } = useToast()
  const [selectedIds, setSelectedIds] = useState<number[]>([])
  const [period, setPeriod] = useState<AttendanceReportPeriod>('MONTHLY')
  const [date, setDate] = useState(todayInputValue())
  const [custom, setCustom] = useState(false)
  const [from, setFrom] = useState(firstOfMonth())
  const [to, setTo] = useState(todayInputValue())
  const [format, setFormat] = useState<ReportFormat>('XLSX')
  const [performanceEmployeeId, setPerformanceEmployeeId] = useState('')
  const [performanceFrom, setPerformanceFrom] = useState(firstOfMonth())
  const [performanceTo, setPerformanceTo] = useState(todayInputValue())
  const [error, setError] = useState<string | null>(null)

  const employees = useQuery({
    queryKey: ['employees', 'active', 'report-picker'],
    queryFn: () => listEmployees({ page: 0, size: 200, active: true }),
  })

  const payroll = useMutation({
    mutationFn: () =>
      downloadPayrollReport({
        employeeIds: selectedIds,
        ...(custom ? { from, to } : { period, date }),
        format,
      }),
    onSuccess: ({ blob, filename }) => {
      setError(null)
      saveBlob(blob, filename ?? `payroll-attendance-${custom ? `${from}_${to}` : date}.${format === 'PDF' ? 'pdf' : 'xlsx'}`)
      toast({ title: 'Payroll report downloaded', tone: 'success' })
    },
    onError: (downloadError: unknown) => {
      setError(responseMessage(downloadError, 'The payroll report could not be downloaded.'))
    },
  })

  const performance = useMutation({
    mutationFn: () => downloadPerformanceReport(Number(performanceEmployeeId), performanceFrom, performanceTo),
    onSuccess: ({ blob, filename }) => {
      setError(null)
      saveBlob(blob, filename ?? `performance-${performanceFrom}_${performanceTo}.pdf`)
      toast({ title: 'Performance report downloaded', tone: 'success' })
    },
    onError: (downloadError: unknown) => {
      setError(responseMessage(downloadError, 'The performance report could not be downloaded.'))
    },
  })

  const activeEmployees = useMemo(() => employees.data?.content ?? [], [employees.data])

  if (employees.isPending) return <PageLoading label="Loading employees for reports…" />

  if (employees.isError) {
    return (
      <div>
        <PageHeader
          description="Payroll attendance exports and the per-employee performance PDF."
          eyebrow="Insights"
          title="Payroll & performance"
        />
        <ErrorState
          description="The employee list could not be loaded, so reports cannot be requested."
          onRetry={() => void employees.refetch()}
          title="Employees unavailable"
        />
      </div>
    )
  }

  return (
    <div>
      <PageHeader
        description="Server-generated Excel and PDF reports from the same attendance calculation as the dashboards. Salary amounts are not part of this release."
        eyebrow="Insights"
        meta={
          <>
            <Badge tone="brand">Max 92 days</Badge>
            <Badge tone="brand">Max 200 employees</Badge>
          </>
        }
        title="Payroll & performance"
      />

      {error && (
        <p className="mb-5 rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-[13px] font-medium text-red-800" role="alert">
          {error}
        </p>
      )}

      {activeEmployees.length === 0 ? (
        <Card>
          <EmptyState
            description="Add active employees before generating a payroll report."
            icon={Users}
            title="No active employees"
          />
        </Card>
      ) : (
        <div className="grid gap-5 xl:grid-cols-[minmax(0,1.2fr)_minmax(0,0.8fr)]">
          <Card>
            <CardHeader
              description="Attendance only: present/absent/leave days, sign-in and sign-out, late, login, net work, break, overtime and shortfall."
              icon={FileSpreadsheet}
              title="Payroll attendance export"
            />
            <CardBody className="space-y-4">
              <fieldset>
                <legend className="text-[13px] font-medium text-slate-700">Employees</legend>
                <div className="mt-2 max-h-52 space-y-1.5 overflow-y-auto rounded-xl border border-slate-200 p-3">
                  <CheckboxField
                    checked={selectedIds.length === 0}
                    id="payroll-all-employees"
                    label="All active employees"
                    onChange={() => setSelectedIds([])}
                  />
                  {activeEmployees.map((employee) => (
                    <label
                      className="flex cursor-pointer items-center gap-2 rounded-lg px-2 py-1.5 text-[13px] text-slate-600 transition hover:bg-slate-50"
                      key={employee.id}
                    >
                      <input
                        checked={selectedIds.includes(employee.id)}
                        className="size-4 rounded border-slate-300 text-primary accent-primary focus:ring-2 focus:ring-primary focus:ring-offset-1"
                        onChange={(event) =>
                          setSelectedIds((current) =>
                            event.target.checked
                              ? [...current, employee.id]
                              : current.filter((id) => id !== employee.id),
                          )
                        }
                        type="checkbox"
                      />
                      {employee.employeeCode} — {employee.firstName} {employee.lastName}
                    </label>
                  ))}
                </div>
              </fieldset>

              <div className="flex flex-wrap gap-2" role="group" aria-label="Payroll period">
                {periods.map((option) => (
                  <Button
                    key={option.id}
                    onClick={() => {
                      setCustom(false)
                      setPeriod(option.id)
                    }}
                    size="sm"
                    variant={!custom && period === option.id ? 'primary' : 'secondary'}
                  >
                    {option.label}
                  </Button>
                ))}
                <Button
                  onClick={() => setCustom(true)}
                  size="sm"
                  variant={custom ? 'primary' : 'secondary'}
                >
                  Custom range
                </Button>
              </div>

              {custom ? (
                <div className="grid gap-3 sm:grid-cols-2">
                  <DateField
                    id="payroll-from"
                    label="From"
                    onChange={(event) => setFrom(event.target.value)}
                    value={from}
                  />
                  <DateField
                    id="payroll-to"
                    label="To"
                    onChange={(event) => setTo(event.target.value)}
                    value={to}
                  />
                </div>
              ) : (
                <DateField
                  id="payroll-date"
                  label="Anchor date"
                  onChange={(event) => setDate(event.target.value)}
                  value={date}
                />
              )}

              <SelectField
                id="payroll-format"
                label="Format"
                onChange={(event) => setFormat(event.target.value as ReportFormat)}
                value={format}
              >
                <option value="XLSX">Excel (.xlsx)</option>
                <option value="PDF">PDF</option>
              </SelectField>

              <div className="rounded-xl border border-slate-200 bg-slate-50/70 px-3.5 py-2.5 text-[11px] leading-5 text-slate-500">
                {custom
                  ? `Range ${formatDateRange(from, to)}`
                  : `Period ${period.toLowerCase()} anchored on ${date}`}
                {' · '}
                {selectedIds.length === 0 ? 'all active employees' : `${selectedIds.length} selected`}
                {' · '}limits: 92 days and 200 employees per request.
              </div>

              <Button
                icon={Download}
                isLoading={payroll.isPending}
                onClick={() => {
                  setError(null)
                  if (custom && from > to) {
                    setError('The From date must be on or before the To date.')
                    return
                  }
                  payroll.mutate()
                }}
                variant="primary"
              >
                Download payroll report
              </Button>
            </CardBody>
          </Card>

          <Card className="h-fit">
            <CardHeader
              description="Per employee: attendance, hours, tasks and break discipline. Metrics only, no composite score."
              icon={FileText}
              title="Performance report (PDF)"
            />
            <CardBody className="space-y-4">
              <SelectField
                id="performance-employee"
                label="Employee"
                onChange={(event) => setPerformanceEmployeeId(event.target.value)}
                value={performanceEmployeeId}
              >
                <option value="">Choose employee</option>
                {activeEmployees.map((employee) => (
                  <option key={employee.id} value={employee.id}>
                    {employee.employeeCode} — {employee.firstName} {employee.lastName}
                  </option>
                ))}
              </SelectField>
              <div className="grid gap-3 sm:grid-cols-2">
                <DateField
                  id="performance-from"
                  label="From"
                  onChange={(event) => setPerformanceFrom(event.target.value)}
                  value={performanceFrom}
                />
                <DateField
                  id="performance-to"
                  label="To"
                  onChange={(event) => setPerformanceTo(event.target.value)}
                  value={performanceTo}
                />
              </div>
              <Button
                disabled={!performanceEmployeeId}
                icon={FileBarChart}
                isLoading={performance.isPending}
                onClick={() => {
                  setError(null)
                  if (performanceFrom > performanceTo) {
                    setError('The From date must be on or before the To date.')
                    return
                  }
                  performance.mutate()
                }}
                variant="secondary"
              >
                Download performance PDF
              </Button>
              <p className="flex items-start gap-2 text-[11px] leading-5 text-slate-500">
                <CalendarRange aria-hidden="true" className="mt-0.5 size-3.5 shrink-0" />
                Punctuality % = (days with a session and no late sign-in / days with a session) ×
                100. Days without a session are excluded.
              </p>
            </CardBody>
          </Card>
        </div>
      )}
    </div>
  )
}
