import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { listNotifications, markNotificationRead } from '../../api/notifications'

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

  if (notifications.isPending) {
    return <p className="py-12 text-center text-sm text-muted" role="status">Loading notifications…</p>
  }
  if (notifications.isError || !notifications.data) {
    return (
      <section>
        <h1 className="text-2xl font-semibold">Notifications</h1>
        <p className="mt-5 rounded-lg border border-rose-200 bg-rose-50 p-4 text-sm text-rose-800" role="alert">
          Notifications could not be loaded.
          <button className="ml-3 font-semibold underline" onClick={() => void notifications.refetch()} type="button">Retry</button>
        </p>
      </section>
    )
  }

  const unread = notifications.data.content.filter((item) => item.readAtUtc === null).length
  return (
    <section>
      <p className="text-xs font-semibold uppercase tracking-wide text-primary">Your updates</p>
      <h1 className="mt-1 text-2xl font-semibold">Notifications</h1>
      <p className="mt-2 text-sm text-muted">{unread} unread notification{unread === 1 ? '' : 's'}.</p>
      <ul className="mt-6 divide-y divide-border rounded-xl border border-border">
        {notifications.data.content.map((item) => (
          <li className={`flex flex-wrap items-start justify-between gap-4 p-4 ${item.readAtUtc === null ? 'bg-indigo-50/40' : 'bg-white'}`} key={item.id}>
            <div>
              <h2 className="font-semibold">{item.title}</h2>
              <p className="mt-1 text-sm leading-6 text-muted">{item.message}</p>
              <p className="mt-2 text-xs text-muted">{new Date(`${item.createdAtUtc}Z`).toLocaleString()}</p>
            </div>
            {item.readAtUtc === null
              ? <button className="min-h-9 rounded-lg border border-border px-3 text-sm font-semibold" disabled={markRead.isPending} onClick={() => markRead.mutate(item.id)} type="button">Mark as read</button>
              : <span className="text-xs font-medium text-muted">Read</span>}
          </li>
        ))}
        {notifications.data.content.length === 0 && <li className="p-10 text-center text-sm text-muted">You have no notifications.</li>}
      </ul>
    </section>
  )
}
