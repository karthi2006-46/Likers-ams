import { useQuery } from '@tanstack/react-query'
import { useEffect, useState } from 'react'
import { Outlet, useLocation } from 'react-router-dom'
import type { AuthenticatedUser } from '../../api/auth'
import { listNotifications } from '../../api/notifications'
import { findNavItem } from '../../app/navigation'
import { SessionContext } from '../../app/session'
import { cn } from '../../lib/cn'
import { SearchCommand } from './SearchCommand'
import { Sidebar } from './Sidebar'
import { Topbar } from './Topbar'

export function ApplicationLayout({
  onSignOut,
  signingOut,
  signOutError,
  user,
}: {
  onSignOut: () => void
  signingOut: boolean
  signOutError?: string | null
  user: AuthenticatedUser
}) {
  const location = useLocation()
  const [collapsed, setCollapsed] = useState(false)
  const [mobileOpen, setMobileOpen] = useState(false)
  const [searchOpen, setSearchOpen] = useState(false)

  const notifications = useQuery({
    queryKey: ['notifications'],
    queryFn: () => listNotifications(),
  })
  const unreadCount =
    notifications.data?.content.filter((item) => item.readAtUtc === null).length ?? 0

  useEffect(() => {
    setMobileOpen(false)
  }, [location.pathname])

  useEffect(() => {
    const current = findNavItem(location.pathname, user.role)
    document.title = current ? `${current.item.label} · Likers AMS` : 'Likers AMS'
  }, [location.pathname, user.role])

  useEffect(() => {
    function onKeyDown(event: KeyboardEvent) {
      if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 'k') {
        event.preventDefault()
        setSearchOpen(true)
      }
    }
    window.addEventListener('keydown', onKeyDown)
    return () => window.removeEventListener('keydown', onKeyDown)
  }, [])

  return (
    <SessionContext.Provider
      value={{ signingOut, signOut: onSignOut, user }}
    >
      <div className="min-h-screen bg-background">
        <a className="skip-link" href="#main-content">
          Skip to main content
        </a>

        <Sidebar
          collapsed={collapsed}
          mobileOpen={mobileOpen}
          onCloseMobile={() => setMobileOpen(false)}
          onSignOut={onSignOut}
          onToggleCollapse={() => setCollapsed((current) => !current)}
          signingOut={signingOut}
          unreadCount={unreadCount}
          user={user}
        />

        {mobileOpen && (
          <button
            aria-label="Close navigation overlay"
            className="fixed inset-0 z-30 bg-slate-950/45 backdrop-blur-[1px] lg:hidden"
            onClick={() => setMobileOpen(false)}
            type="button"
          />
        )}

        <div
          className={cn(
            'flex min-h-screen flex-col transition-[padding] duration-300 ease-out',
            collapsed
              ? 'lg:pl-[var(--sidebar-width-collapsed)]'
              : 'lg:pl-[var(--sidebar-width)]',
          )}
        >
          <Topbar
            onOpenMobileNav={() => setMobileOpen(true)}
            onOpenSearch={() => setSearchOpen(true)}
            onSignOut={onSignOut}
            signingOut={signingOut}
            user={user}
          />
          <main
            className="mx-auto w-full max-w-[1560px] flex-1 px-4 pb-16 pt-6 sm:px-6 lg:px-8 lg:pt-8"
            id="main-content"
            tabIndex={-1}
          >
            {signOutError && (
              <div
                className="mb-4 rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm font-medium text-red-700"
                role="alert"
              >
                {signOutError}
              </div>
            )}
            <Outlet />
          </main>
          <footer className="mt-auto border-t border-slate-200/80 px-4 py-5 text-xs text-slate-500 sm:px-6 lg:px-8">
            <div className="mx-auto flex w-full max-w-[1560px] flex-wrap items-center justify-between gap-2">
              <p>© {new Date().getFullYear()} Likers Software Solutions</p>
              <p className="font-medium">Attendance Management System</p>
            </div>
          </footer>
        </div>

        <SearchCommand
          onClose={() => setSearchOpen(false)}
          open={searchOpen}
          role={user.role}
        />
      </div>
    </SessionContext.Provider>
  )
}
