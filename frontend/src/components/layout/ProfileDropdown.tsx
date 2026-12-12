import { ChevronDown, KeyRound, LogOut, UserRound } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import { Link, useLocation } from 'react-router-dom'
import type { AuthenticatedUser } from '../../api/auth'
import { cn } from '../../lib/cn'
import { Avatar } from '../ui/Avatar'

export function ProfileDropdown({
  onSignOut,
  signingOut,
  user,
}: {
  onSignOut: () => void
  signingOut: boolean
  user: AuthenticatedUser
}) {
  const [open, setOpen] = useState(false)
  const containerRef = useRef<HTMLDivElement>(null)
  const triggerRef = useRef<HTMLButtonElement>(null)
  const location = useLocation()
  const roleLabel = user.role === 'ADMIN' ? 'Administrator' : 'Employee'

  useEffect(() => {
    setOpen(false)
  }, [location.pathname])

  useEffect(() => {
    if (!open) return
    function onKeyDown(event: KeyboardEvent) {
      if (event.key === 'Escape') {
        setOpen(false)
        triggerRef.current?.focus()
      }
    }
    document.addEventListener('keydown', onKeyDown)
    return () => document.removeEventListener('keydown', onKeyDown)
  }, [open])

  return (
    <div className="relative" ref={containerRef}>
      <button
        aria-expanded={open}
        aria-haspopup="menu"
        aria-label={`Open profile menu for ${user.loginId} (${roleLabel})`}
        className={cn(
          'flex min-h-10 items-center gap-2 rounded-xl border border-transparent py-1 pl-1 pr-2 transition hover:border-slate-200 hover:bg-slate-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary focus-visible:ring-offset-2',
          open && 'border-slate-200 bg-slate-50',
        )}
        onClick={() => setOpen((current) => !current)}
        ref={triggerRef}
        type="button"
      >
        <Avatar name={user.loginId} size="sm" />
        <span className="hidden min-w-0 text-left md:block">
          <span className="block max-w-[9rem] truncate text-[13px] font-semibold leading-4 text-ink">
            {user.loginId}
          </span>
          <span className="block text-[11px] leading-4 text-muted">{roleLabel}</span>
        </span>
        <ChevronDown
          aria-hidden="true"
          className={cn('size-3.5 text-slate-400 transition-transform', open && 'rotate-180')}
        />
      </button>

      {open && (
        <>
          <div
            className="fixed inset-0 z-40"
            onMouseDown={() => setOpen(false)}
            role="presentation"
          />
          <div
            aria-label="Profile menu"
            className="absolute right-0 top-full z-50 mt-2 w-64 overflow-hidden rounded-xl border border-slate-200 bg-white p-1.5 shadow-pop animate-scale-in"
            role="menu"
          >
            <div className="flex items-center gap-2.5 rounded-lg bg-slate-50/80 px-2.5 py-2.5">
              <Avatar name={user.loginId} size="md" />
              <div className="min-w-0">
                <p className="truncate text-[13px] font-semibold text-ink">{user.loginId}</p>
                <p className="text-[11px] text-muted">{roleLabel} account</p>
              </div>
            </div>
            <div className="my-1 h-px bg-slate-100" role="separator" />
            <Link
              className="flex items-center gap-2.5 rounded-lg px-2.5 py-2 text-[13px] font-medium text-slate-600 transition hover:bg-slate-100 hover:text-slate-900 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
              onClick={() => setOpen(false)}
              role="menuitem"
              to="/profile"
            >
              <UserRound aria-hidden="true" className="size-4" />
              Profile & security
            </Link>
            <Link
              className="flex items-center gap-2.5 rounded-lg px-2.5 py-2 text-[13px] font-medium text-slate-600 transition hover:bg-slate-100 hover:text-slate-900 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary"
              onClick={() => setOpen(false)}
              role="menuitem"
              to="/profile#password"
            >
              <KeyRound aria-hidden="true" className="size-4" />
              Change password
            </Link>
            <div className="my-1 h-px bg-slate-100" role="separator" />
            <button
              className="flex w-full items-center gap-2.5 rounded-lg px-2.5 py-2 text-left text-[13px] font-medium text-red-600 transition hover:bg-red-50 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-primary disabled:cursor-not-allowed disabled:opacity-50"
              disabled={signingOut}
              onClick={() => {
                setOpen(false)
                onSignOut()
              }}
              role="menuitem"
              type="button"
            >
              <LogOut aria-hidden="true" className="size-4" />
              {signingOut ? 'Signing out…' : 'Sign out'}
            </button>
          </div>
        </>
      )}
    </div>
  )
}
