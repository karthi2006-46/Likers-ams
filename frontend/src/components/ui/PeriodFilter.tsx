import type { AttendanceReportPeriod } from '../../api/reports'
import { DateField } from './Form'

const periods: Array<{ id: AttendanceReportPeriod; label: string }> = [
  { id: 'DAILY', label: 'Daily' },
  { id: 'WEEKLY', label: 'Weekly' },
  { id: 'MONTHLY', label: 'Monthly' },
]

/** One reusable filter for tasks, approvals and notifications. */
export function PeriodFilter({
  date,
  idPrefix = 'period',
  onDateChange,
  onPeriodChange,
  period,
  includeYearly = false,
}: {
  date: string
  idPrefix?: string
  onDateChange: (value: string) => void
  onPeriodChange: (value: AttendanceReportPeriod) => void
  period: AttendanceReportPeriod
  includeYearly?: boolean
}) {
  const options = includeYearly
    ? [...periods, { id: 'YEARLY' as const, label: 'Yearly' }]
    : periods
  return (
    <div className="flex flex-wrap items-end gap-3">
      <div aria-label="Period" className="flex flex-wrap gap-1.5" role="group">
        {options.map((option) => (
          <button
            aria-pressed={period === option.id}
            className={
              period === option.id
                ? 'min-h-9 rounded-lg bg-brand-600 px-3 text-xs font-semibold text-white shadow-sm transition'
                : 'min-h-9 rounded-lg border border-slate-200 bg-white px-3 text-xs font-semibold text-slate-600 shadow-sm transition hover:bg-slate-50'
            }
            key={option.id}
            onClick={() => onPeriodChange(option.id)}
            type="button"
          >
            {option.label}
          </button>
        ))}
      </div>
      <DateField
        containerClassName="w-44"
        id={`${idPrefix}-date`}
        label="Anchor date"
        onChange={(event) => onDateChange(event.target.value)}
        value={date}
      />
    </div>
  )
}
