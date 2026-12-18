import { useQuery } from '@tanstack/react-query'
import { BarChart3, CalendarDays, Clock3, Coffee, FileBarChart, Timer } from 'lucide-react'
import { useMemo } from 'react'
import {
  Bar,
  BarChart,
  CartesianGrid,
  ResponsiveContainer,
  Tooltip as RechartsTooltip,
  XAxis,
  YAxis,
} from 'recharts'
import { getAttendanceHistory, type AttendanceRecord } from '../../api/attendance'
import { StatusBadge } from '../../components/ui/Badge'
import { Card, CardBody, CardHeader } from '../../components/ui/Card'
import { ChartContainer } from '../../components/ui/ChartContainer'
import { DashboardStatCard } from '../../components/ui/DashboardStatCard'
import { LinkButton } from '../../components/ui/LinkButton'
import { PageHeader } from '../../components/ui/PageHeader'
import { ErrorState, PageLoading } from '../../components/ui/States'
import { formatDuration, formatShortDate, formatWorkday } from '../../lib/format'

export default function MyHours() {
  const history = useQuery({
    queryKey: ['attendance', 'history'],
    queryFn: () => getAttendanceHistory(),
  })

  const records = useMemo(() => history.data?.content ?? [], [history.data])
  const totals = useMemo(() => {
    const worked = records.reduce((sum, record) => sum + record.workedSeconds, 0)
    const breaks = records.reduce((sum, record) => sum + record.breakSeconds, 0)
    return {
      worked,
      breaks,
      average: records.length === 0 ? 0 : Math.round(worked / records.length),
    }
  }, [records])

  const chartData = useMemo(
    () =>
      [...records]
        .slice(0, 12)
        .reverse()
        .map((record) => ({
          day: formatShortDate(record.workday),
          net: Math.round((record.workedSeconds / 3600) * 10) / 10,
          breaks: Math.round((record.breakSeconds / 3600) * 10) / 10,
        })),
    [records],
  )

  if (history.isPending) return <PageLoading label="Loading your hours…" />

  if (history.isError) {
    return (
      <div>
        <PageHeader
          description="Net work and break totals from your recorded attendance."
          eyebrow="My time"
          title="My hours"
        />
        <ErrorState
          description="Your recorded hours could not be loaded. Check your connection and try again."
          onRetry={() => void history.refetch()}
          title="Hours unavailable"
        />
      </div>
    )
  }

  return (
    <div>
      <PageHeader
        actions={
          <LinkButton icon={FileBarChart} to="/reports" variant="secondary">
            Attendance report
          </LinkButton>
        }
        description="Your recorded time at a glance. Net work excludes every recorded break, and nothing here is estimated."
        eyebrow="My time"
        meta={
          <>
            <StatusBadge status="ACTIVE" label={`${records.length} sessions`} />
            <span className="inline-flex items-center gap-1.5 rounded-full border border-slate-200 bg-white px-2.5 py-0.5 text-xs font-medium text-slate-500">
              <CalendarDays aria-hidden="true" className="size-3.5 text-slate-400" />
              Recent attendance window
            </span>
          </>
        }
        title="My hours"
      />

      <section aria-label="Hours summary" className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <DashboardStatCard
          detail="Across all recent sessions"
          icon={Timer}
          label="Net work time"
          tone="brand"
          value={formatDuration(totals.worked)}
        />
        <DashboardStatCard
          detail="Excluded from net work"
          icon={Coffee}
          label="Break time"
          tone="warning"
          value={formatDuration(totals.breaks)}
        />
        <DashboardStatCard
          detail={`${records.length} recorded sessions`}
          icon={Clock3}
          label="Average session"
          tone="info"
          value={formatDuration(totals.average)}
        />
        <DashboardStatCard
          detail="Sessions closed out"
          icon={BarChart3}
          label="Completed"
          tone="success"
          value={String(records.filter((record) => record.state === 'COMPLETED').length)}
        />
      </section>

      <div className="mt-5 grid gap-5 xl:grid-cols-[minmax(0,1.3fr)_minmax(0,0.7fr)]">
        <ChartContainer
          description="Hours per recorded workday. Hover a bar for exact values."
          height={300}
          summary={`Net work hours for the last ${chartData.length} recorded sessions.`}
          title="Recent daily hours"
        >
          <ResponsiveContainer height="100%" width="100%">
            <BarChart data={chartData} margin={{ bottom: 0, left: -16, right: 4, top: 8 }}>
              <CartesianGrid stroke="#E2E8F0" strokeDasharray="3 3" vertical={false} />
              <XAxis
                axisLine={false}
                dataKey="day"
                fontSize={11}
                interval="preserveStartEnd"
                stroke="#94A3B8"
                tickLine={false}
              />
              <YAxis
                axisLine={false}
                fontSize={11}
                stroke="#94A3B8"
                tickFormatter={(value: number) => `${value}h`}
                tickLine={false}
                width={44}
              />
              <RechartsTooltip
                contentStyle={{
                  border: '1px solid #E2E8F0',
                  borderRadius: 10,
                  fontSize: 12,
                  boxShadow: '0 12px 32px -18px rgba(15, 23, 42, 0.28)',
                }}
                formatter={(value, name) => [
                  `${Number(value).toFixed(1)} h`,
                  name === 'net' ? 'Net work' : 'Breaks',
                ]}
              />
              <Bar dataKey="net" fill="#2563EB" maxBarSize={36} radius={[4, 4, 0, 0]} />
              <Bar dataKey="breaks" fill="#F59E0B" maxBarSize={36} radius={[4, 4, 0, 0]} />
            </BarChart>
          </ResponsiveContainer>
        </ChartContainer>

        <Card>
          <CardHeader
            description="The most recent sessions, newest first."
            icon={Clock3}
            title="Session log"
          />
          <CardBody className="space-y-1">
            {records.length === 0 ? (
              <p className="py-8 text-center text-sm text-muted">No attendance sessions yet.</p>
            ) : (
              records.slice(0, 7).map((record: AttendanceRecord) => (
                <div
                  className="flex items-center justify-between gap-3 rounded-lg px-1.5 py-2.5"
                  key={record.id ?? record.workday}
                >
                  <div className="min-w-0">
                    <p className="truncate text-[13px] font-medium text-ink">
                      {formatWorkday(record.workday)}
                    </p>
                    <p className="text-[11px] text-slate-500">
                      {record.breaks.length} break{record.breaks.length === 1 ? '' : 's'} ·{' '}
                      {formatDuration(record.breakSeconds)} paused
                    </p>
                  </div>
                  <div className="flex shrink-0 items-center gap-2">
                    <StatusBadge status={record.state} />
                    <span className="w-16 text-right text-xs font-semibold text-slate-600 tabular">
                      {formatDuration(record.workedSeconds)}
                    </span>
                  </div>
                </div>
              ))
            )}
          </CardBody>
        </Card>
      </div>

      <Card className="mt-5">
        <CardHeader
          description="Every recent recorded session with its break deduction."
          icon={CalendarDays}
          title="Recorded totals"
        />
        <CardBody className="p-0">
          <div className="overflow-x-auto">
            <table className="w-full min-w-[720px] text-left">
              <caption className="sr-only">Recent hours by workday</caption>
              <thead className="bg-slate-50/80">
                <tr>
                  {['Workday', 'Clock in', 'Clock out', 'Net work', 'Breaks', 'State'].map(
                    (heading) => (
                      <th
                        className="whitespace-nowrap border-b border-slate-200 px-4 py-3 text-[11px] font-semibold uppercase tracking-[0.06em] text-slate-500"
                        key={heading}
                        scope="col"
                      >
                        {heading}
                      </th>
                    ),
                  )}
                </tr>
              </thead>
              <tbody className="divide-y divide-slate-100">
                {records.map((record) => (
                  <tr className="transition-colors hover:bg-slate-50/70" key={record.id ?? record.workday}>
                    <td className="whitespace-nowrap px-4 py-3 text-[13px] font-medium text-ink">
                      {formatWorkday(record.workday)}
                    </td>
                    <td className="whitespace-nowrap px-4 py-3 text-[13px] text-slate-600 tabular">
                      {record.clockInAtUtc
                        ? new Intl.DateTimeFormat(undefined, {
                            hour: 'numeric',
                            minute: '2-digit',
                            timeZone: record.timezoneId,
                          }).format(new Date(`${record.clockInAtUtc}Z`))
                        : '—'}
                    </td>
                    <td className="whitespace-nowrap px-4 py-3 text-[13px] text-slate-600 tabular">
                      {record.clockOutAtUtc
                        ? new Intl.DateTimeFormat(undefined, {
                            hour: 'numeric',
                            minute: '2-digit',
                            timeZone: record.timezoneId,
                          }).format(new Date(`${record.clockOutAtUtc}Z`))
                        : '—'}
                    </td>
                    <td className="whitespace-nowrap px-4 py-3 text-[13px] font-semibold text-slate-700 tabular">
                      {formatDuration(record.workedSeconds)}
                    </td>
                    <td className="whitespace-nowrap px-4 py-3 text-[13px] text-slate-600 tabular">
                      {formatDuration(record.breakSeconds)}
                    </td>
                    <td className="px-4 py-3">
                      <StatusBadge status={record.state} />
                    </td>
                  </tr>
                ))}
              </tbody>
            </table>
          </div>
          {records.length === 0 && (
            <p className="px-6 py-10 text-center text-sm text-muted">
              No hours have been recorded yet.
            </p>
          )}
        </CardBody>
      </Card>
    </div>
  )
}

