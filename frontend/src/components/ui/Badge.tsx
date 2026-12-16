import type { ReactNode } from 'react'
import { cn } from '../../lib/cn'
import { humanize } from '../../lib/format'

export type BadgeTone = 'neutral' | 'brand' | 'info' | 'success' | 'warning' | 'danger'

const tones: Record<BadgeTone, string> = {
  neutral: 'border-slate-200 bg-slate-50 text-slate-600',
  brand: 'border-brand-200 bg-brand-50 text-brand-700',
  info: 'border-sky-200 bg-sky-50 text-sky-700',
  success: 'border-emerald-200 bg-emerald-50 text-emerald-700',
  warning: 'border-amber-200 bg-amber-50 text-amber-700',
  danger: 'border-red-200 bg-red-50 text-red-700',
}

const dots: Record<BadgeTone, string> = {
  neutral: 'bg-slate-400',
  brand: 'bg-brand-500',
  info: 'bg-sky-500',
  success: 'bg-emerald-500',
  warning: 'bg-amber-500',
  danger: 'bg-red-500',
}

export function Badge({
  children,
  className,
  dot = false,
  tone = 'neutral',
}: {
  children: ReactNode
  className?: string
  dot?: boolean
  tone?: BadgeTone
}) {
  return (
    <span
      className={cn(
        'inline-flex items-center gap-1.5 whitespace-nowrap rounded-full border px-2.5 py-0.5 text-xs font-medium',
        tones[tone],
        className,
      )}
    >
      {dot && <span aria-hidden="true" className={cn('size-1.5 rounded-full', dots[tone])} />}
      {children}
    </span>
  )
}

type StatusDefinition = { label: string; tone: BadgeTone; dot?: boolean }

const statuses: Record<string, StatusDefinition> = {
  NOT_STARTED: { label: 'Not started', tone: 'neutral' },
  WORKING: { label: 'Working', tone: 'success', dot: true },
  ON_BREAK: { label: 'On break', tone: 'warning', dot: true },
  COMPLETED: { label: 'Completed', tone: 'info' },
  TODO: { label: 'To do', tone: 'neutral' },
  IN_PROGRESS: { label: 'In progress', tone: 'info', dot: true },
  ON_HOLD: { label: 'On hold', tone: 'warning' },
  DONE: { label: 'Done', tone: 'success' },
  CANCELLED: { label: 'Cancelled', tone: 'neutral' },
  BLOCKED: { label: 'Blocked', tone: 'danger' },
  SCHEDULED: { label: 'Scheduled', tone: 'success' },
  PENDING: { label: 'Pending', tone: 'warning' },
  ACCEPTED: { label: 'Accepted', tone: 'success' },
  APPROVED: { label: 'Approved', tone: 'success' },
  REJECTED: { label: 'Rejected', tone: 'danger' },
  SUBMITTED: { label: 'Submitted', tone: 'info' },
  DRAFT: { label: 'Draft', tone: 'warning' },
  INCOMPLETE: { label: 'Incomplete', tone: 'danger' },
  NEEDS_REVIEW: { label: 'Needs review', tone: 'warning' },
  ON_LEAVE: { label: 'On leave', tone: 'info' },
  HOLIDAY: { label: 'Holiday', tone: 'success' },
  WEEKLY_OFF: { label: 'Weekly off', tone: 'neutral' },
  LATE: { label: 'Late', tone: 'warning' },
  HALF_DAY: { label: 'Half day', tone: 'warning' },
  LOW: { label: 'Low', tone: 'neutral' },
  MEDIUM: { label: 'Medium', tone: 'info' },
  HIGH: { label: 'High', tone: 'warning' },
  URGENT: { label: 'Urgent', tone: 'danger' },
  ACTIVE: { label: 'Active', tone: 'success', dot: true },
  INACTIVE: { label: 'Inactive', tone: 'neutral' },
  PAID: { label: 'Paid', tone: 'success' },
  UNPAID: { label: 'Unpaid', tone: 'warning' },
}

export function StatusBadge({
  status,
  label,
  className,
}: {
  status: string
  label?: string
  className?: string
}) {
  const definition = statuses[status] ?? { label: humanize(status), tone: 'neutral' as const }
  return (
    <Badge className={className} dot={definition.dot} tone={definition.tone}>
      {label ?? definition.label}
    </Badge>
  )
}
