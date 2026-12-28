import { useQuery } from '@tanstack/react-query'
import {
  BarChart3,
  CalendarDays,
  CheckCircle2,
  Coffee,
  FileBarChart,
  Timer,
} from 'lucide-react'
import { useState, type FormEvent } from 'react'
import {
  getAttendanceReport,
  type AttendanceReportPeriod,
} from '../../api/reports'
import { AvatarWithName } from '../../components/ui/Avatar'
import { Button } from '../../components/ui/Button'
import { Card, CardBody, CardHeader } from '../../components/ui/Card'
import { DashboardStatCard } from '../../components/ui/DashboardStatCard'
import { DataTable } from '../../components/ui/DataTable'
import { DateField, SelectField } from '../../components/ui/Form'
import { PageHeader } from '../../components/ui/PageHeader'
import { ErrorState } from '../../components/ui/States'
import { formatDuration, formatShortDate } from '../../lib/format'

const periodLabels: Record<AttendanceReportPeriod, string> = {
  DAILY: 'Daily',
  WEEKLY: 'Weekly',
  MONTHLY: 'Monthly',
  YEARLY: 'Yearly',
}

function localDateInputValue(): string {
  const now = new Date()
  const month = String(now.getMonth() + 1).padStart(2, '0')
  const day = String(now.getDate()).padStart(2, '0')
  return `${now.getFullYear()}-${month}-${day}`
}

export default function AttendanceReports({ role }: { role: 'ADMIN' | 'EMPLOYEE' }) {
  const isAdmin = role === 'ADMIN'
  const [period, setPeriod] = useState<AttendanceReportPeriod>('DAILY')
  const [date, setDate] = useState(localDateInputValue)
  const [request, setRequest] = useState({
    period: 'DAILY' as AttendanceReportPeriod,
    date: localDateInputValue(),
  })
  const report = useQuery({
    queryKey: ['reports', 'attendance', request.period, request.date, role],
    queryFn: () => getAttendanceReport(request.period, request.date, role),
    enabled: Boolean(request.date),
    retry: false,
  })

  function runReport(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    setRequest({ period, date })
  }

  return (
    <div>
      <PageHeader
        description={`Daily, weekly and monthly recorded attendance totals${
          isAdmin ? ' across the team' : ' for your own records'
        }. Missing sessions are never inferred.`}
        eyebrow="Reporting"
        meta={
          report.data && (
            <>
              <CalendarDays aria-hidden="true" className="size-4 text-slate-400" />
              <span className="text-xs font-medium text-slate-500">
                {formatShortDate(report.data.from)} – {formatShortDate(report.data.to)}
              </span>
            </>
          )
        }
        title="Attendance reports"
      />

      <Card className="mb-5">
        <CardHeader
          description="Choose a period and an anchor date. The server calculates the reporting window."
          icon={FileBarChart}
          title="Report parameters"
        />
        <CardBody>
          <form
            className="grid gap-4 sm:grid-cols-[minmax(0,1fr)_minmax(0,1fr)_auto] sm:items-end"
            onSubmit={runReport}
          >
            <SelectField
              id="report-period"
              label="Report period"
              onChange={(event) => setPeriod(event.target.value as AttendanceReportPeriod)}
              value={period}
            >
              {(Object.entries(periodLabels) as Array<[AttendanceReportPeriod, string]>).map(
                ([value, label]) => (
                  <option key={value} value={value}>
                    {label}
                  </option>
                ),
              )}
            </SelectField>
            <DateField
              id="report-date"
              label="Report date"
              onChange={(event) => setDate(event.target.value)}
              required
              value={date}
            />
            <Button icon={BarChart3} type="submit" variant="primary">
              Run report
            </Button>
          </form>
        </CardBody>
      </Card>

      {report.isPending ? (
        <div className="space-y-4">
          <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
            {Array.from({ length: 4 }, (_, index) => (
              <div
                className="h-28 animate-pulse rounded-2xl border border-slate-200 bg-white"
                key={index}
              />
            ))}
          </div>
          <div className="h-72 animate-pulse rounded-2xl border border-slate-200 bg-white" />
          <span className="sr-only" role="status">
            Loading attendance report…
          </span>
        </div>
      ) : report.isError ? (
        <ErrorState
          description="The attendance report could not be loaded. Check the date and try again."
          onRetry={() => void report.refetch()}
          retryLabel="Retry"
          title="Attendance report unavailable"
        />
      ) : report.data ? (
        <>
          <section aria-label="Report summary" className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
            <DashboardStatCard
              detail={`${periodLabels[report.data.period]} window`}
              icon={CalendarDays}
              label="Sessions recorded"
              tone="brand"
              value={report.data.totalSessions.toLocaleString()}
            />
            <DashboardStatCard
              detail="Sessions with a clock-out"
              icon={CheckCircle2}
              label="Completed sessions"
              tone="success"
              value={report.data.completedSessions.toLocaleString()}
            />
            <DashboardStatCard
              detail="Breaks excluded"
              icon={Timer}
              label="Net work time"
              tone="info"
              value={formatDuration(report.data.totalWorkedSeconds)}
            />
            <DashboardStatCard
              detail="Tracked separately"
              icon={Coffee}
              label="Break time"
              tone="warning"
              value={formatDuration(report.data.totalBreakSeconds)}
            />
          </section>

          <p className="mt-4 rounded-xl border border-sky-200 bg-sky-50/70 px-4 py-3 text-[13px] leading-5 text-sky-900">
            This report includes recorded attendance sessions only. Missing sessions and pay
            classifications are not inferred.
          </p>
          <p className="mt-2 text-xs text-slate-500">
            Generated {report.data.generatedAtUtc.replace('T', ' ')} UTC ·{' '}
            {periodLabels[report.data.period]} report
          </p>

          <Card className="mt-4">
            <CardHeader
              description="Recorded totals by employee for the selected period."
              icon={FileBarChart}
              title="Employee totals"
            />
            <CardBody className="p-0">
              <DataTable
                caption="Attendance report by employee"
                columns={[
                  {
                    id: 'employee',
                    header: 'Employee',
                    cell: (employee: (typeof report.data.employees)[number]) => (
                      <AvatarWithName
                        name={employee.employeeName}
                        secondary={employee.employeeCode}
                        size="sm"
                      />
                    ),
                  },
                  {
                    id: 'sessions',
                    header: 'Sessions',
                    cell: (employee: (typeof report.data.employees)[number]) => (
                      <span className="text-[13px] font-medium text-slate-700 tabular">
                        {employee.sessionCount}
                      </span>
                    ),
                  },
                  {
                    id: 'completed',
                    header: 'Completed',
                    cell: (employee: (typeof report.data.employees)[number]) => (
                      <span className="text-[13px] text-slate-600 tabular">
                        {employee.completedSessionCount}
                      </span>
                    ),
                  },
                  {
                    id: 'net',
                    header: 'Net work',
                    cell: (employee: (typeof report.data.employees)[number]) => (
                      <span className="whitespace-nowrap text-[13px] font-semibold text-slate-700 tabular">
                        {formatDuration(employee.workedSeconds)}
                      </span>
                    ),
                  },
                  {
                    id: 'breaks',
                    header: 'Breaks',
                    cell: (employee: (typeof report.data.employees)[number]) => (
                      <span className="whitespace-nowrap text-[13px] text-slate-600 tabular">
                        {formatDuration(employee.breakSeconds)}
                      </span>
                    ),
                  },
                ]}
                data={report.data.employees}
                emptyDescription="Try a different period or anchor date to review another window."
                emptyIcon={FileBarChart}
                emptyTitle="No attendance sessions found for this period."
                getRowKey={(employee) => employee.employeeId}
                minWidthClassName="min-w-[720px]"
              />
            </CardBody>
          </Card>
        </>
      ) : null}
    </div>
  )
}
