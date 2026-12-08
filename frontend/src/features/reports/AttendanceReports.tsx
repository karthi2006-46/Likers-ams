import { useQuery } from '@tanstack/react-query'
import { useState, type FormEvent } from 'react'
import { getAttendanceReport, type AttendanceReportPeriod } from '../../api/reports'

const periodLabels: Record<AttendanceReportPeriod, string> = {
  DAILY: 'Daily',
  WEEKLY: 'Weekly',
  MONTHLY: 'Monthly',
}

const inputClass = 'mt-1.5 min-h-11 w-full rounded-lg border border-border bg-white px-3 text-sm text-slate-900 outline-none focus:border-primary focus:ring-2 focus:ring-indigo-100'

function localDateInputValue(): string {
  const now = new Date()
  const month = String(now.getMonth() + 1).padStart(2, '0')
  const day = String(now.getDate()).padStart(2, '0')
  return `${now.getFullYear()}-${month}-${day}`
}

function formatDuration(seconds: number): string {
  const totalMinutes = Math.floor(seconds / 60)
  return `${Math.floor(totalMinutes / 60)}h ${totalMinutes % 60}m`
}

function formatDate(date: string): string {
  return new Date(`${date}T00:00:00`).toLocaleDateString()
}

export default function AttendanceReports({ role }: { role: 'ADMIN' | 'EMPLOYEE' }) {
  const [period, setPeriod] = useState<AttendanceReportPeriod>('DAILY')
  const [date, setDate] = useState(localDateInputValue)
  const [request, setRequest] = useState({ period: 'DAILY' as AttendanceReportPeriod, date: localDateInputValue() })
  const report = useQuery({
    queryKey: ['reports', 'attendance', request.period, request.date],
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
      <header className="mb-6">
        <p className="text-xs font-semibold uppercase tracking-[0.16em] text-primary">Reporting</p>
        <h1 className="mt-1 text-2xl font-bold tracking-tight text-slate-950">Attendance reports</h1>
        <p className="mt-2 text-sm text-muted">
          Daily, weekly, and monthly recorded attendance totals{role === 'EMPLOYEE' ? ' for your own records' : ''}.
        </p>
      </header>

      <form className="mb-6 grid gap-4 rounded-xl border border-border bg-slate-50 p-4 sm:grid-cols-[1fr_1fr_auto] sm:items-end" onSubmit={runReport}>
        <label className="block text-sm font-medium">
          Report period
          <select className={inputClass} onChange={(event) => setPeriod(event.target.value as AttendanceReportPeriod)} value={period}>
            {Object.entries(periodLabels).map(([value, label]) => <option key={value} value={value}>{label}</option>)}
          </select>
        </label>
        <label className="block text-sm font-medium">
          Report date
          <input className={inputClass} onChange={(event) => setDate(event.target.value)} required type="date" value={date} />
        </label>
        <button className="min-h-11 rounded-lg bg-primary px-5 text-sm font-semibold text-white hover:bg-indigo-700" type="submit">
          Run report
        </button>
      </form>

      {report.isPending ? (
        <p className="py-12 text-center text-sm text-muted" role="status">Loading attendance report…</p>
      ) : report.isError ? (
        <div className="rounded-xl border border-rose-200 bg-rose-50 p-5 text-sm text-rose-800" role="alert">
          <p>Attendance report could not be loaded.</p>
          <button className="mt-3 min-h-10 rounded-lg border border-rose-300 px-4 font-semibold" onClick={() => void report.refetch()} type="button">
            Retry
          </button>
        </div>
      ) : report.data ? (
        <>
          <p className="mb-4 text-sm text-muted">
            {periodLabels[report.data.period]} · {formatDate(report.data.from)} – {formatDate(report.data.to)}
          </p>
          <dl className="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
            <Summary label="Sessions recorded" value={report.data.totalSessions.toLocaleString()} />
            <Summary label="Completed sessions" value={report.data.completedSessions.toLocaleString()} />
            <Summary label="Net work time" value={formatDuration(report.data.totalWorkedSeconds)} />
            <Summary label="Break time" value={formatDuration(report.data.totalBreakSeconds)} />
          </dl>
          <p className="mt-5 rounded-lg border border-indigo-100 bg-indigo-50 px-4 py-3 text-sm text-indigo-900">
            This report includes recorded attendance sessions only. Missing sessions and pay classifications are not inferred.
          </p>
          <div className="mt-6 overflow-x-auto rounded-xl border border-border">
            <table className="w-full min-w-[680px] text-left text-sm">
              <thead className="bg-slate-50 text-xs uppercase tracking-wide text-muted">
                <tr>
                  <th className="px-4 py-3 font-semibold" scope="col">Employee</th>
                  <th className="px-4 py-3 font-semibold" scope="col">Sessions</th>
                  <th className="px-4 py-3 font-semibold" scope="col">Completed</th>
                  <th className="px-4 py-3 font-semibold" scope="col">Net work</th>
                  <th className="px-4 py-3 font-semibold" scope="col">Breaks</th>
                </tr>
              </thead>
              <tbody className="divide-y divide-border">
                {report.data.employees.map((employee) => (
                  <tr key={employee.employeeId}>
                    <td className="px-4 py-3">
                      <p className="font-semibold text-slate-900">{employee.employeeName}</p>
                      <p className="mt-0.5 text-xs text-muted">{employee.employeeCode}</p>
                    </td>
                    <td className="px-4 py-3">{employee.sessionCount}</td>
                    <td className="px-4 py-3">{employee.completedSessionCount}</td>
                    <td className="px-4 py-3">{formatDuration(employee.workedSeconds)}</td>
                    <td className="px-4 py-3">{formatDuration(employee.breakSeconds)}</td>
                  </tr>
                ))}
                {report.data.employees.length === 0 && (
                  <tr><td className="px-4 py-10 text-center text-muted" colSpan={5}>No attendance sessions found for this period.</td></tr>
                )}
              </tbody>
            </table>
          </div>
        </>
      ) : null}
    </div>
  )
}

function Summary({ label, value }: { label: string; value: string }) {
  return (
    <div className="rounded-xl border border-border bg-white p-4">
      <dt className="text-sm text-muted">{label}</dt>
      <dd className="mt-2 text-xl font-bold text-slate-950">{value}</dd>
    </div>
  )
}
