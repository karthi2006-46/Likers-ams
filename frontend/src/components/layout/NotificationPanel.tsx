import { ArrowRight, Bell, CalendarDays, Check, CheckSquare, Clock3, type LucideIcon } from 'lucide-react'
import { Link } from 'react-router-dom'
import type { NotificationItem } from '../../api/notifications'
import { cn } from '../../lib/cn'
import { formatDateTime } from '../../lib/format'
import { Button } from '../ui/Button'
import { LoadingSkeleton } from '../ui/States'

function iconFor(category: string): LucideIcon {
  if (category.includes('LEAVE')) return CalendarDays
  if (category.includes('TASK')) return CheckSquare
  if (category.includes('ATTENDANCE')) return Clock3
  return Bell
}

export function NotificationPanel({
  isError,
  isLoading,
  isMarkingAll,
  isMarkingRead,
  items,
  onMarkAllRead,
  onMarkRead,
  onRetry,
  unreadCount,
}: {
  isError: boolean
  isLoading: boolean
  isMarkingAll: boolean
  isMarkingRead: boolean
  items: NotificationItem[]
  onMarkAllRead: () => void
  onMarkRead: (id: number) => void
  onRetry: () => void
  unreadCount: number
}) {
  return (
    <div
      aria-label="Notifications"
      className="w-[380px] max-w-[calc(100vw-2rem)] overflow-hidden rounded-xl border border-slate-200 bg-white shadow-pop animate-scale-in"
    >
      <div className="flex items-center justify-between border-b border-slate-100 px-4 py-3">
        <div>
          <p className="text-sm font-semibold text-ink">Notifications</p>
          <p className="text-xs text-muted">
            {unreadCount === 0 ? 'You are all caught up' : `${unreadCount} unread`}
          </p>
        </div>
        <div className="flex items-center gap-3">
          {unreadCount > 0 && (
            <button
              className="inline-flex items-center gap-1 text-xs font-semibold text-slate-500 transition hover:text-slate-800 disabled:opacity-50"
              disabled={isMarkingAll}
              onClick={onMarkAllRead}
              type="button"
            >
              <Check aria-hidden="true" className="size-3.5" />
              Mark all read
            </button>
          )}
          <Link
            className="inline-flex items-center gap-1 text-xs font-semibold text-brand-600 hover:text-brand-700"
            to="/notifications"
          >
            View all
            <ArrowRight aria-hidden="true" className="size-3.5" />
          </Link>
        </div>
      </div>
      <div className="max-h-[22rem] overflow-y-auto">
        {isLoading ? (
          <div className="px-4 py-5">
            <LoadingSkeleton label="Loading notifications" lines={3} />
          </div>
        ) : isError ? (
          <div className="px-4 py-6 text-center">
            <p className="text-sm text-red-700">Notifications could not be loaded.</p>
            <Button className="mt-3" onClick={onRetry} size="sm" variant="secondary">
              Try again
            </Button>
          </div>
        ) : items.length === 0 ? (
          <div className="px-4 py-10 text-center">
            <Bell aria-hidden="true" className="mx-auto size-6 text-slate-300" />
            <p className="mt-2 text-sm font-medium text-slate-600">No notifications yet</p>
            <p className="mt-1 text-xs text-muted">Updates about your work will appear here.</p>
          </div>
        ) : (
          <ul className="divide-y divide-slate-100">
            {items.slice(0, 5).map((item) => {
              const Icon = iconFor(item.category)
              const unread = item.readAtUtc === null
              return (
                <li
                  className={cn('flex gap-3 px-4 py-3', unread ? 'bg-brand-50/40' : 'bg-white')}
                  key={item.id}
                >
                  <span className="mt-0.5 inline-flex size-8 shrink-0 items-center justify-center rounded-lg bg-slate-100 text-slate-500">
                    <Icon aria-hidden="true" className="size-4" />
                  </span>
                  <div className="min-w-0 flex-1">
                    <div className="flex items-start justify-between gap-2">
                      <p className="text-[13px] font-semibold leading-5 text-ink">{item.title}</p>
                      {unread && (
                        <span
                          aria-label="Unread"
                          className="mt-1.5 size-1.5 shrink-0 rounded-full bg-brand-500"
                        />
                      )}
                    </div>
                    <p className="mt-0.5 line-clamp-2 text-xs leading-5 text-muted">{item.message}</p>
                    <div className="mt-1.5 flex items-center justify-between gap-2">
                      <time className="text-[11px] text-slate-400" dateTime={`${item.createdAtUtc}Z`}>
                        {formatDateTime(item.createdAtUtc)}
                      </time>
                      {unread && (
                        <button
                          aria-label={`Mark ${item.title} as read`}
                          className="inline-flex items-center gap-1 rounded text-[11px] font-semibold text-brand-600 transition hover:text-brand-700 disabled:opacity-50"
                          disabled={isMarkingRead}
                          onClick={() => onMarkRead(item.id)}
                          type="button"
                        >
                          <Check aria-hidden="true" className="size-3" />
                          Mark read
                        </button>
                      )}
                    </div>
                  </div>
                </li>
              )
            })}
          </ul>
        )}
      </div>
      <div className="border-t border-slate-100 bg-slate-50/60 px-4 py-2.5">
        <Link
          className="flex items-center justify-center gap-1.5 text-xs font-semibold text-slate-600 hover:text-slate-900"
          to="/notifications"
        >
          Open notification centre
          <ArrowRight aria-hidden="true" className="size-3.5" />
        </Link>
      </div>
    </div>
  )
}
