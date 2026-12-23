import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import { Bell, Menu, Search } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { useLocation } from 'react-router-dom'
import {
  getUnreadNotificationCount,
  listNotifications,
  markAllNotificationsRead,
  markNotificationRead,
} from '../../api/notifications'
import type { AuthenticatedUser } from '../../api/auth'
import { findNavItem } from '../../app/navigation'
import { cn } from '../../lib/cn'
import { Breadcrumbs } from '../ui/Breadcrumbs'
import { NotificationPanel } from './NotificationPanel'
import { ProfileDropdown } from './ProfileDropdown'

export function Topbar({
  onOpenMobileNav,
  onOpenSearch,
  onSignOut,
  signingOut,
  user,
}: {
  onOpenMobileNav: () => void
  onOpenSearch: () => void
  onSignOut: () => void
  signingOut: boolean
  user: AuthenticatedUser
}) {
  const location = useLocation()
  const queryClient = useQueryClient()
  const [notificationsOpen, setNotificationsOpen] = useState(false)
  const notificationsButtonRef = useRef<HTMLButtonElement>(null)

  const notifications = useQuery({
    queryKey: ['notifications'],
    queryFn: () => listNotifications(),
  })
  const unread = useQuery({
    queryKey: ['notifications', 'unread'],
    queryFn: getUnreadNotificationCount,
  })

  const markRead = useMutation({
    mutationFn: markNotificationRead,
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ['notifications'] }),
        queryClient.invalidateQueries({ queryKey: ['notifications', 'unread'] }),
      ])
    },
  })
  const markAll = useMutation({
    mutationFn: markAllNotificationsRead,
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ['notifications'] }),
        queryClient.invalidateQueries({ queryKey: ['notifications', 'unread'] }),
      ])
    },
  })

  const unreadCount =
    unread.data ??
    notifications.data?.content.filter((item) => item.readAtUtc === null).length ??
    0

  useEffect(() => {
    setNotificationsOpen(false)
  }, [location.pathname])

  useEffect(() => {
    if (!notificationsOpen) return
    function onKeyDown(event: KeyboardEvent) {
      if (event.key === 'Escape') {
        setNotificationsOpen(false)
        notificationsButtonRef.current?.focus()
      }
    }
    document.addEventListener('keydown', onKeyDown)
    return () => document.removeEventListener('keydown', onKeyDown)
  }, [notificationsOpen])

  const current = findNavItem(location.pathname, user.role)
  const breadcrumbs = current
    ? [{ label: current.section.label }, { label: current.item.label }]
    : [{ label: 'Dashboard' }]

  return (
    <header className="sticky top-0 z-30 border-b border-slate-200 bg-white/85 backdrop-blur-md">
      <div className="flex h-[68px] items-center gap-3 px-4 sm:px-6 lg:px-8">
        <button
          aria-label="Open navigation"
          className="inline-flex size-10 shrink-0 items-center justify-center rounded-lg border border-slate-200 bg-white text-slate-600 transition hover:bg-slate-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary focus-visible:ring-offset-2 lg:hidden"
          onClick={onOpenMobileNav}
          type="button"
        >
          <Menu aria-hidden="true" className="size-[18px]" />
        </button>

        <div className="hidden min-w-0 md:block">
          <Breadcrumbs items={breadcrumbs} />
        </div>
        <p className="truncate text-sm font-semibold text-ink md:hidden">
          {current?.item.label ?? 'Dashboard'}
        </p>

        <div className="ml-auto flex items-center gap-1.5 sm:gap-2">
          <button
            aria-label="Search workspace"
            className="hidden min-h-9 items-center gap-2 rounded-lg border border-slate-200 bg-white px-2.5 text-[13px] text-slate-500 shadow-sm transition hover:border-slate-300 hover:bg-slate-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary focus-visible:ring-offset-2 sm:inline-flex"
            onClick={onOpenSearch}
            type="button"
          >
            <Search aria-hidden="true" className="size-4 text-slate-400" />
            <span className="hidden lg:inline">Search…</span>
            <kbd className="hidden rounded border border-slate-200 bg-slate-50 px-1.5 py-0.5 font-sans text-[10px] font-semibold text-slate-400 lg:inline">
              Ctrl K
            </kbd>
          </button>
          <button
            aria-label="Search"
            className="inline-flex size-9 items-center justify-center rounded-lg text-slate-500 transition hover:bg-slate-100 hover:text-slate-700 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary sm:hidden"
            onClick={onOpenSearch}
            type="button"
          >
            <Search aria-hidden="true" className="size-[18px]" />
          </button>

          <div className="relative">
            <button
              aria-expanded={notificationsOpen}
              aria-haspopup="dialog"
              aria-label={
                unreadCount > 0 ? `Notifications, ${unreadCount} unread` : 'Notifications'
              }
              className={cn(
                'relative inline-flex size-9 items-center justify-center rounded-lg text-slate-500 transition hover:bg-slate-100 hover:text-slate-700 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary focus-visible:ring-offset-2',
                notificationsOpen && 'bg-slate-100 text-slate-700',
              )}
              onClick={() => setNotificationsOpen((current) => !current)}
              ref={notificationsButtonRef}
              type="button"
            >
              <Bell aria-hidden="true" className="size-[18px]" />
              {unreadCount > 0 && (
                <span
                  aria-hidden="true"
                  className="absolute right-1.5 top-1.5 flex size-4 items-center justify-center rounded-full bg-primary text-[9px] font-bold leading-none text-white ring-2 ring-white"
                >
                  {unreadCount > 9 ? '9+' : unreadCount}
                </span>
              )}
            </button>
            {notificationsOpen && (
              <>
                <div
                  className="fixed inset-0 z-30"
                  onMouseDown={() => setNotificationsOpen(false)}
                  role="presentation"
                />
                <div className="absolute right-0 top-full z-40 mt-2">
                  <NotificationPanel
                    isError={notifications.isError}
                    isLoading={notifications.isPending}
                    isMarkingAll={markAll.isPending}
                    isMarkingRead={markRead.isPending}
                    items={notifications.data?.content ?? []}
                    onMarkAllRead={() => markAll.mutate()}
                    onMarkRead={(id) => markRead.mutate(id)}
                    onRetry={() => void notifications.refetch()}
                    unreadCount={unreadCount}
                  />
                </div>
              </>
            )}
          </div>

          <span aria-hidden="true" className="mx-1 hidden h-6 w-px bg-slate-200 sm:block" />

          <ProfileDropdown onSignOut={onSignOut} signingOut={signingOut} user={user} />
        </div>
      </div>
    </header>
  )
}
