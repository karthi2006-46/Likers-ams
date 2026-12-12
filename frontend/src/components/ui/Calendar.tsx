import { ChevronLeft, ChevronRight } from 'lucide-react'
import { cn } from '../../lib/cn'
import { formatMonth } from '../../lib/format'

export interface CalendarEvent {
  id: string | number
  date: string
  label: string
  tone?: 'brand' | 'success' | 'warning'
}

const eventTones = {
  brand: 'bg-brand-50 text-brand-700 ring-brand-100',
  success: 'bg-emerald-50 text-emerald-700 ring-emerald-100',
  warning: 'bg-amber-50 text-amber-800 ring-amber-100',
}

const weekdays = ['Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday', 'Saturday']

function dateKey(year: number, monthIndex: number, day: number): string {
  return `${year}-${String(monthIndex + 1).padStart(2, '0')}-${String(day).padStart(2, '0')}`
}

function rowsForMonth(month: Date): Array<Array<number | null>> {
  const year = month.getFullYear()
  const monthIndex = month.getMonth()
  const firstWeekday = new Date(year, monthIndex, 1).getDay()
  const daysInMonth = new Date(year, monthIndex + 1, 0).getDate()
  const totalCells = Math.ceil((firstWeekday + daysInMonth) / 7) * 7
  const cells = Array.from({ length: totalCells }, (_, index) => {
    const day = index - firstWeekday + 1
    return day > 0 && day <= daysInMonth ? day : null
  })
  return Array.from({ length: totalCells / 7 }, (_, index) =>
    cells.slice(index * 7, index * 7 + 7),
  )
}

export function Calendar({
  ariaLabel,
  className,
  events,
  month,
  onMonthChange,
}: {
  ariaLabel: string
  className?: string
  events: CalendarEvent[]
  month: Date
  onMonthChange: (month: Date) => void
}) {
  const year = month.getFullYear()
  const monthIndex = month.getMonth()
  const today = new Date()
  const todayKey = dateKey(today.getFullYear(), today.getMonth(), today.getDate())
  const rows = rowsForMonth(month)

  return (
    <div className={cn('rounded-2xl border border-slate-200 bg-white shadow-card', className)}>
      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-slate-100 px-4 py-3.5 sm:px-5">
        <div>
          <p className="text-[11px] font-semibold uppercase tracking-[0.12em] text-brand-600">Calendar</p>
          <h2 className="mt-0.5 text-base font-semibold tracking-tight text-ink">{formatMonth(month)}</h2>
        </div>
        <div className="flex items-center gap-1.5">
          <button
            aria-label="Previous month"
            className="inline-flex size-8 items-center justify-center rounded-lg border border-slate-200 bg-white text-slate-600 transition hover:bg-slate-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
            onClick={() => onMonthChange(new Date(year, monthIndex - 1, 1))}
            type="button"
          >
            <ChevronLeft aria-hidden="true" className="size-4" />
          </button>
          <button
            aria-label="Next month"
            className="inline-flex size-8 items-center justify-center rounded-lg border border-slate-200 bg-white text-slate-600 transition hover:bg-slate-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
            onClick={() => onMonthChange(new Date(year, monthIndex + 1, 1))}
            type="button"
          >
            <ChevronRight aria-hidden="true" className="size-4" />
          </button>
        </div>
      </div>
      <div className="overflow-x-auto">
        <table aria-label={ariaLabel} className="w-full min-w-[640px] table-fixed border-collapse">
          <thead>
            <tr>
              {weekdays.map((weekday) => (
                <th
                  className="border-b border-slate-100 bg-slate-50/60 px-2 py-2 text-left text-[10px] font-semibold uppercase tracking-[0.08em] text-slate-500"
                  key={weekday}
                  scope="col"
                >
                  <span className="lg:hidden">{weekday.slice(0, 3)}</span>
                  <span className="hidden lg:inline">{weekday}</span>
                </th>
              ))}
            </tr>
          </thead>
          <tbody>
            {rows.map((week, weekIndex) => (
              <tr key={weekIndex}>
                {week.map((day, dayIndex) => {
                  const key = day === null ? null : dateKey(year, monthIndex, day)
                  const dayEvents = key
                    ? events.filter((event) => event.date === key)
                    : []
                  const isToday = key === todayKey
                  return (
                    <td
                      aria-hidden={day === null || undefined}
                      className={cn(
                        'h-[88px] border-b border-r border-slate-100 p-1.5 align-top last:border-r-0',
                        day === null ? 'bg-slate-50/40' : 'bg-white',
                      )}
                      key={`${weekIndex}-${dayIndex}`}
                    >
                      {day !== null && (
                        <>
                          <span
                            className={cn(
                              'inline-flex size-6 items-center justify-center rounded-md text-xs font-medium',
                              isToday
                                ? 'bg-primary text-white shadow-sm'
                                : 'text-slate-600',
                            )}
                          >
                            {day}
                          </span>
                          <ul className="mt-1 space-y-1">
                            {dayEvents.slice(0, 2).map((event) => (
                              <li
                                className={cn(
                                  'truncate rounded px-1.5 py-0.5 text-[10px] font-medium ring-1 ring-inset',
                                  eventTones[event.tone ?? 'brand'],
                                )}
                                key={event.id}
                                title={event.label}
                              >
                                {event.label}
                              </li>
                            ))}
                            {dayEvents.length > 2 && (
                              <li className="px-1 text-[10px] font-medium text-slate-500">
                                +{dayEvents.length - 2} more
                              </li>
                            )}
                          </ul>
                        </>
                      )}
                    </td>
                  )
                })}
              </tr>
            ))}
          </tbody>
        </table>
      </div>
    </div>
  )
}
