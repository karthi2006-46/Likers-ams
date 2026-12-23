import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  Bell,
  BellRing,
  CheckCheck,
  Inbox,
  MailOpen,
  Settings2,
} from 'lucide-react'
import { useState } from 'react'
import {
  getUnreadNotificationCount,
  listNotificationPreferences,
  listNotifications,
  markAllNotificationsRead,
  markNotificationRead,
  updateNotificationPreference,
  type NotificationPreference,
} from '../../api/notifications'
import type { AttendanceReportPeriod } from '../../api/reports'
import { Badge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardBody, CardHeader } from '../../components/ui/Card'
import { DashboardStatCard } from '../../components/ui/DashboardStatCard'
import { SelectField } from '../../components/ui/Form'
import { PageHeader } from '../../components/ui/PageHeader'
import { PeriodFilter } from '../../components/ui/PeriodFilter'
import { EmptyState, ErrorState, PageLoading } from '../../components/ui/States'
import { useToast } from '../../components/ui/Toast'
import { responseMessage } from '../../lib/errors'
import { formatDateTime, humanize, todayInputValue } from '../../lib/format'

export default function Notifications() {
  const queryClient = useQueryClient()
  const { toast } = useToast()
  const [period, setPeriod] = useState<AttendanceReportPeriod>('DAILY')
  const [date, setDate] = useState(todayInputValue())
  const [readFilter, setReadFilter] = useState<'UNREAD' | 'READ' | 'ALL'>('UNREAD')
  const notifications = useQuery({
    queryKey: ['notifications', period, date, readFilter],
    queryFn: () =>
      listNotifications({
        period,
        date,
        read: readFilter === 'ALL' ? undefined : readFilter === 'READ',
      }),
  })
  const unread = useQuery({
    queryKey: ['notifications', 'unread'],
    queryFn: getUnreadNotificationCount,
  })
  const preferences = useQuery({
    queryKey: ['notifications', 'preferences'],
    queryFn: listNotificationPreferences,
  })

  async function refreshAll() {
    await Promise.all([
      queryClient.invalidateQueries({ queryKey: ['notifications'] }),
      queryClient.invalidateQueries({ queryKey: ['notifications', 'unread'] }),
    ])
  }

  const markRead = useMutation({
    mutationFn: markNotificationRead,
    onSuccess: refreshAll,
  })
  const markAll = useMutation({
    mutationFn: markAllNotificationsRead,
    onSuccess: async (marked) => {
      await refreshAll()
      toast({
        title: 'All notifications marked read',
        description: `${marked} notification${marked === 1 ? '' : 's'} acknowledged.`,
        tone: 'success',
      })
    },
    onError: (error: unknown) => {
      toast({
        title: 'Could not mark all read',
        description: responseMessage(error, 'Try again in a moment.'),
        tone: 'error',
      })
    },
  })
  const updatePreference = useMutation({
    mutationFn: updateNotificationPreference,
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['notifications', 'preferences'] })
    },
    onError: (error: unknown) => {
      toast({
        title: 'Preference could not be saved',
        description: responseMessage(error, 'Try again in a moment.'),
        tone: 'error',
      })
    },
  })

  if (notifications.isPending) return <PageLoading label="Loading notifications…" />
  if (notifications.isError || !notifications.data) {
    return (
      <div>
        <PageHeader
          description="Your latest account, leave, attendance and task updates."
          eyebrow="Personal"
          title="Notifications"
        />
        <ErrorState
          description="Notifications could not be loaded. Check your connection and try again."
          onRetry={() => void notifications.refetch()}
          retryLabel="Retry"
          title="Notifications unavailable"
        />
      </div>
    )
  }

  const items = notifications.data.content
  const unreadCount = unread.data ?? items.filter((item) => item.readAtUtc === null).length
  const read = items.length - unreadCount
  const preferenceGroups = (preferences.data ?? []).reduce<Record<string, NotificationPreference[]>>(
    (groups, preference) => {
      groups[preference.category] = [...(groups[preference.category] ?? []), preference]
      return groups
    },
    {},
  )

  return (
    <div>
      <PageHeader
        actions={
          <Button
            disabled={unreadCount === 0 || markAll.isPending}
            icon={CheckCheck}
            isLoading={markAll.isPending}
            onClick={() => markAll.mutate()}
            variant="secondary"
          >
            Mark all read
          </Button>
        }
        description="Every update generated for your account, newest first. Marking a notification as read never changes the underlying business record."
        eyebrow="Personal"
        meta={
          <Badge dot tone={unreadCount > 0 ? 'brand' : 'success'}>
            {unreadCount > 0 ? `${unreadCount} unread` : 'All caught up'}
          </Badge>
        }
        title="Notifications"
      />

      <div className="mb-5 flex flex-wrap items-end gap-4">
        <PeriodFilter
          date={date}
          idPrefix="notifications"
          onDateChange={setDate}
          onPeriodChange={setPeriod}
          period={period}
        />
        <SelectField
          containerClassName="w-44"
          id="notification-read-filter"
          label="Read state"
          onChange={(event) => setReadFilter(event.target.value as 'UNREAD' | 'READ' | 'ALL')}
          value={readFilter}
        >
          <option value="UNREAD">Unread</option>
          <option value="READ">Read</option>
          <option value="ALL">All</option>
        </SelectField>
      </div>

      <section aria-label="Notification summary" className="mb-5 grid gap-4 sm:grid-cols-3">
        <DashboardStatCard
          detail="All notifications in this view"
          icon={Bell}
          label="Total"
          tone="brand"
          value={String(items.length)}
        />
        <DashboardStatCard
          detail="Still waiting for your attention"
          icon={BellRing}
          label="Unread"
          tone={unreadCount > 0 ? 'warning' : 'success'}
          value={String(unreadCount)}
        />
        <DashboardStatCard
          detail="Already acknowledged"
          icon={CheckCheck}
          label="Read"
          tone="neutral"
          value={String(read)}
        />
      </section>

      <div className="grid gap-5 xl:grid-cols-[minmax(0,1.2fr)_minmax(0,0.8fr)]">
        <Card>
          <CardBody className="p-0">
            {items.length === 0 ? (
              <EmptyState
                description="Updates about leave, attendance reviews, tasks and account changes will appear here."
                icon={Inbox}
                title="You have no notifications"
              />
            ) : (
              <ul className="divide-y divide-slate-100">
                {items.map((item) => {
                  const isUnread = item.readAtUtc === null
                  return (
                    <li
                      className={
                        isUnread
                          ? 'flex flex-wrap items-start justify-between gap-4 bg-brand-50/40 px-5 py-4 sm:px-6'
                          : 'flex flex-wrap items-start justify-between gap-4 bg-white px-5 py-4 sm:px-6'
                      }
                      key={item.id}
                    >
                      <div className="flex min-w-0 items-start gap-3">
                        <span
                          className={
                            isUnread
                              ? 'mt-0.5 inline-flex size-9 shrink-0 items-center justify-center rounded-lg bg-brand-100 text-brand-700'
                              : 'mt-0.5 inline-flex size-9 shrink-0 items-center justify-center rounded-lg bg-slate-100 text-slate-500'
                          }
                        >
                          {isUnread ? (
                            <BellRing aria-hidden="true" className="size-[18px]" />
                          ) : (
                            <MailOpen aria-hidden="true" className="size-[18px]" />
                          )}
                        </span>
                        <div className="min-w-0">
                          <div className="flex flex-wrap items-center gap-2">
                            <h2 className="text-[13px] font-semibold text-ink">{item.title}</h2>
                            <Badge tone={isUnread ? 'brand' : 'neutral'}>
                              {humanize(item.category)}
                            </Badge>
                            {isUnread && (
                              <span className="inline-flex items-center gap-1 text-[11px] font-semibold text-brand-700">
                                <span aria-hidden="true" className="size-1.5 rounded-full bg-brand-500" />
                                Unread
                              </span>
                            )}
                          </div>
                          <p className="mt-1 max-w-2xl text-[13px] leading-5 text-slate-600">
                            {item.message}
                          </p>
                          <p className="mt-2 text-[11px] text-slate-400">
                            {formatDateTime(item.createdAtUtc)}
                          </p>
                        </div>
                      </div>
                      {isUnread ? (
                        <Button
                          disabled={markRead.isPending}
                          icon={CheckCheck}
                          onClick={() => markRead.mutate(item.id)}
                          size="sm"
                          variant="secondary"
                        >
                          Mark as read
                        </Button>
                      ) : (
                        <span className="inline-flex items-center gap-1 text-[11px] font-medium text-slate-400">
                          <CheckCheck aria-hidden="true" className="size-3.5" />
                          Read
                        </span>
                      )}
                    </li>
                  )
                })}
              </ul>
            )}
          </CardBody>
        </Card>

        <Card className="h-fit">
          <CardHeader
            description="Choose which channels may reach you. Critical account and attendance notices stay on."
            icon={Settings2}
            title="Notification preferences"
          />
          <CardBody className="space-y-4">
            {preferences.isPending ? (
              <p className="py-4 text-center text-sm text-muted" role="status">
                Loading preferences…
              </p>
            ) : preferences.isError ? (
              <ErrorState
                description="Preferences could not be loaded."
                onRetry={() => void preferences.refetch()}
                title="Preferences unavailable"
              />
            ) : Object.keys(preferenceGroups).length === 0 ? (
              <EmptyState
                description="Preference choices appear once the server exposes them."
                icon={Settings2}
                title="No preferences"
              />
            ) : (
              Object.entries(preferenceGroups).map(([category, group]) => (
                <div className="rounded-xl border border-slate-200 p-3.5" key={category}>
                  <div className="flex items-center justify-between gap-2">
                    <p className="text-[13px] font-semibold text-ink">{humanize(category)}</p>
                    {group[0]?.critical && <Badge tone="danger">Critical</Badge>}
                  </div>
                  <div className="mt-2 space-y-2">
                    {group.map((preference) => (
                      <label
                        className="flex items-center justify-between gap-3 text-[12px] text-slate-600"
                        key={`${preference.category}-${preference.channel}`}
                      >
                        <span>{humanize(preference.channel)}</span>
                        <input
                          checked={preference.enabled}
                          className="size-4 rounded border-slate-300 text-primary accent-primary focus:ring-2 focus:ring-primary focus:ring-offset-1 disabled:opacity-50"
                          disabled={preference.critical || updatePreference.isPending}
                          onChange={(event) =>
                            updatePreference.mutate({
                              category: preference.category,
                              channel: preference.channel,
                              enabled: event.target.checked,
                            })
                          }
                          type="checkbox"
                        />
                      </label>
                    ))}
                  </div>
                  {group[0]?.critical && (
                    <p className="mt-2 text-[11px] leading-4 text-slate-500">
                      Critical notices cannot be disabled.
                    </p>
                  )}
                </div>
              ))
            )}
          </CardBody>
        </Card>
      </div>
    </div>
  )
}
