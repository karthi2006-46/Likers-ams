import {
  LogOut,
  PanelLeftClose,
  PanelLeftOpen,
  X,
} from 'lucide-react'
import { useState } from 'react'
import { NavLink } from 'react-router-dom'
import { sectionsForRole, type AppRole } from '../../app/navigation'
import { cn } from '../../lib/cn'
import type { AuthenticatedUser } from '../../api/auth'
import { Avatar } from '../ui/Avatar'
import { Button } from '../ui/Button'
import { Modal } from '../ui/Modal'
import { Tooltip } from '../ui/Tooltip'

const SIGN_OUT_MESSAGE =
  "Today's work is completed. Signing out will close your attendance for today. Do you want to sign out?"

export function Sidebar({
  collapsed,
  mobileOpen,
  onClearSignOutError,
  onCloseMobile,
  onSignOut,
  onToggleCollapse,
  signOutError,
  signingOut,
  unreadCount,
  user,
}: {
  collapsed: boolean
  mobileOpen: boolean
  onClearSignOutError?: () => void
  onCloseMobile: () => void
  onSignOut: () => void
  onToggleCollapse: () => void
  signOutError?: string | null
  signingOut: boolean
  unreadCount: number
  user: AuthenticatedUser
}) {
  const [confirmOpen, setConfirmOpen] = useState(false)
  const sections = sectionsForRole(user.role as AppRole)
  const roleLabel = user.role === 'ADMIN' ? 'Administrator' : 'Employee'

  function closeDialog() {
    setConfirmOpen(false)
    onClearSignOutError?.()
  }

  return (
    <aside
      aria-label="Sidebar"
      className={cn(
        'fixed inset-y-0 left-0 z-40 flex w-[var(--sidebar-width)] flex-col bg-navy text-white transition-[width,transform] duration-300 ease-out lg:translate-x-0',
        mobileOpen ? 'translate-x-0 shadow-pop' : '-translate-x-full',
        collapsed && 'lg:w-[var(--sidebar-width-collapsed)]',
      )}
    >
      <div
        className={cn(
          'flex h-[68px] shrink-0 items-center gap-2.5 border-b border-white/10 px-4',
          collapsed && 'lg:justify-center lg:px-2',
        )}
      >
        <NavLink
          aria-label="Likers AMS home"
          className="flex min-w-0 items-center gap-2.5 rounded-lg focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-400 focus-visible:ring-offset-2 focus-visible:ring-offset-navy"
          onClick={onCloseMobile}
          to="/"
        >
          <span className="relative inline-flex size-9 shrink-0 items-center justify-center rounded-xl bg-white text-lg font-black tracking-tight text-navy shadow-sm">
            L
            <span aria-hidden="true" className="absolute bottom-1.5 right-1.5 size-1 rounded-full bg-brand-500" />
          </span>
          <span className={cn('min-w-0', collapsed && 'lg:hidden')}>
            <span className="block truncate text-[15px] font-semibold leading-tight tracking-tight">
              Likers <span className="text-brand-300">AMS</span>
            </span>
            <span className="mt-0.5 block truncate text-[10px] font-medium uppercase tracking-[0.14em] text-slate-400">
              Attendance suite
            </span>
          </span>
        </NavLink>
        <button
          aria-label="Close sidebar"
          className="ml-auto inline-flex size-8 items-center justify-center rounded-lg text-slate-300 transition hover:bg-white/10 hover:text-white focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-400 lg:hidden"
          onClick={onCloseMobile}
          type="button"
        >
          <X aria-hidden="true" className="size-4" />
        </button>
      </div>

      <nav aria-label="Primary navigation" className="scrollbar-none flex-1 overflow-y-auto px-2.5 py-4">
        {sections.map((section, sectionIndex) => (
          <div className={cn(sectionIndex > 0 && 'mt-5')} key={section.label}>
            <p
              className={cn(
                'mb-1.5 px-2.5 text-[10px] font-semibold uppercase tracking-[0.16em] text-slate-500',
                collapsed && 'lg:px-0 lg:text-center lg:text-[0px] lg:before:content-["•"] lg:before:text-[10px] lg:before:text-slate-600',
              )}
            >
              {section.label}
            </p>
            <ul className="space-y-0.5">
              {section.items.map((item) => {
                const Icon = item.icon
                const isNotifications = item.to === '/notifications'
                return (
                  <li key={`${section.label}-${item.label}`}>
                    <NavLink
                      aria-label={collapsed ? item.label : undefined}
                      className={({ isActive }) =>
                        cn(
                          'group relative flex min-h-10 items-center gap-2.5 rounded-lg px-2.5 text-[13px] font-medium transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-400 focus-visible:ring-offset-2 focus-visible:ring-offset-navy',
                          isActive
                            ? 'bg-white/10 text-white before:absolute before:inset-y-2 before:left-0 before:w-0.5 before:rounded-full before:bg-brand-400'
                            : 'text-slate-300 hover:bg-white/[0.06] hover:text-white',
                          collapsed && 'lg:justify-center lg:px-0',
                        )
                      }
                      end={item.end}
                      onClick={onCloseMobile}
                      title={collapsed ? item.label : undefined}
                      to={item.to}
                    >
                      {({ isActive }) => (
                        <>
                          <Icon
                            aria-hidden="true"
                            className={cn(
                              'size-[18px] shrink-0',
                              isActive ? 'text-brand-300' : 'text-slate-400 group-hover:text-slate-200',
                            )}
                          />
                          <span className={cn('truncate', collapsed && 'lg:sr-only')}>
                            {item.label}
                          </span>
                          {isNotifications && unreadCount > 0 && (
                            <span
                              aria-label={`${unreadCount} unread`}
                              className={cn(
                                'ml-auto inline-flex min-w-5 items-center justify-center rounded-full bg-brand-500 px-1.5 py-0.5 text-[10px] font-semibold leading-none text-white',
                                collapsed &&
                                  'lg:absolute lg:right-2 lg:top-2 lg:size-1.5 lg:min-w-0 lg:p-0 lg:text-transparent',
                              )}
                            >
                              {unreadCount > 9 ? '9+' : unreadCount}
                            </span>
                          )}
                        </>
                      )}
                    </NavLink>
                  </li>
                )
              })}
            </ul>
          </div>
        ))}
      </nav>

      <div className="shrink-0 border-t border-white/10 p-2.5">
        <button
          aria-label={collapsed ? 'Expand sidebar' : 'Collapse sidebar'}
          className={cn(
            'mb-1.5 hidden min-h-9 w-full items-center gap-2.5 rounded-lg px-2.5 text-[12px] font-medium text-slate-400 transition hover:bg-white/[0.06] hover:text-white focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-400 lg:flex',
            collapsed && 'lg:justify-center lg:px-0',
          )}
          onClick={onToggleCollapse}
          type="button"
        >
          {collapsed ? (
            <PanelLeftOpen aria-hidden="true" className="size-4" />
          ) : (
            <PanelLeftClose aria-hidden="true" className="size-4" />
          )}
          <span className={cn(collapsed && 'lg:sr-only')}>Collapse</span>
        </button>
        <div
          className={cn(
            'flex items-center gap-2.5 rounded-xl bg-white/[0.04] p-2',
            collapsed && 'lg:flex-col lg:gap-1.5 lg:px-0 lg:py-2',
          )}
        >
          <Avatar className="ring-white/20" name={user.loginId} size="sm" />
          <div className={cn('min-w-0 flex-1', collapsed && 'lg:hidden')}>
            <p className="truncate text-[13px] font-semibold text-white" title={user.loginId}>
              {user.loginId}
            </p>
            <p className="text-[11px] text-slate-400">{roleLabel}</p>
          </div>
          <Tooltip label={signingOut ? 'Signing out…' : 'Sign out'} side="top">
            <button
              aria-label="Sign out"
              className="inline-flex size-8 items-center justify-center rounded-lg text-slate-400 transition hover:bg-white/10 hover:text-white focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-brand-400 disabled:cursor-not-allowed disabled:opacity-50"
              disabled={signingOut}
              onClick={() => setConfirmOpen(true)}
              type="button"
            >
              <LogOut aria-hidden="true" className="size-4" />
            </button>
          </Tooltip>
        </div>
      </div>

      <Modal
        description={SIGN_OUT_MESSAGE}
        footer={
          <>
            <Button disabled={signingOut} onClick={closeDialog} variant="secondary">
              Cancel
            </Button>
            <Button
              disabled={signingOut}
              isLoading={signingOut}
              onClick={() => onSignOut()}
              variant="primary"
            >
              Sign out
            </Button>
          </>
        }
        onClose={closeDialog}
        open={confirmOpen}
        size="sm"
        title="Sign out"
      >
        {signOutError && (
          <p
            className="rounded-lg border border-red-200 bg-red-50 px-3.5 py-2.5 text-sm text-red-700"
            role="alert"
          >
            {signOutError}
          </p>
        )}
      </Modal>
    </aside>
  )
}
