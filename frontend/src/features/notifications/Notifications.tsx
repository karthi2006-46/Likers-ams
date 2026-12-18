import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  Bell,
  BellRing,
  CheckCheck,
  Inbox,
  MailOpen,
} from 'lucide-react'
import { listNotifications, markNotificationRead } from '../../api/notifications'
import { Badge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardBody } from '../../components/ui/Card'
import { DashboardStatCard } from '../../components/ui/DashboardStatCard'
import { PageHeader } from '../../components/ui/PageHeader'
import { EmptyState, ErrorState, PageLoading } from '../../components/ui/States'
import { formatDateTime, humanize } from '../../lib/format'

export default function Notifications() {
  const queryClient = useQueryClient()
  const notifications = useQuery({
    queryKey: ['notifications'],
    queryFn: listNotifications,
  })
  const markRead = useMutation({
    mutationFn: markNotificationRead,
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['notifications'] })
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
  const unread = items.filter((item) => item.readAtUtc === null).length
  const read = items.length - unread

  return (
    <div>
      <PageHeader
        description="Every update generated for your account, newest first. Marking a notification as read never changes the underlying business record."
        eyebrow="Personal"
        meta={
          <Badge dot tone={unread > 0 ? 'brand' : 'success'}>
            {unread > 0 ? `${unread} unread` : 'All caught up'}
          </Badge>
        }
        title="Notifications"
      />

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
          tone={unread > 0 ? 'warning' : 'success'}
          value={String(unread)}
        />
        <DashboardStatCard
          detail="Already acknowledged"
          icon={CheckCheck}
          label="Read"
          tone="neutral"
          value={String(read)}
        />
      </section>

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
    </div>
  )
}
