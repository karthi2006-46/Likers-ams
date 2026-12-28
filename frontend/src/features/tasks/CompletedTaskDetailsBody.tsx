import { Clock3, MessageSquare, Timer } from 'lucide-react'
import type { TaskExtensionStatus } from '../../api/tasks'
import { Badge, StatusBadge } from '../../components/ui/Badge'
import { formatDateTime, formatDuration, formatShortDate } from '../../lib/format'

export interface CompletedExtensionLine {
  status: TaskExtensionStatus
  reason: string
  reviewerReason: string | null
  requestedAtUtc: string
  reviewedAtUtc: string | null
}

export interface CompletedCommentLine {
  commentText: string
  createdAtUtc: string
  employeeName?: string | null
}

export interface CompletedTimerSegment {
  startedAtUtc: string
  endedAtUtc: string | null
  durationSeconds: number
}

export function CompletedTaskBadges({ archived }: { archived: boolean }) {
  return (
    <div className="mt-1 flex flex-wrap items-center gap-2">
      <StatusBadge status="COMPLETED" label="Completed" />
      {archived && <Badge tone="neutral">Legacy archived</Badge>}
    </div>
  )
}

export function CompletedExtensionHistory({
  requests,
}: {
  requests: CompletedExtensionLine[]
}) {
  return (
    <div className="border-t border-slate-100 pt-3">
      <p className="flex items-center gap-1.5 text-[10px] font-semibold uppercase tracking-wide text-slate-400">
        <Clock3 aria-hidden="true" className="size-3.5" />
        Extension request history
      </p>
      {requests.length === 0 ? (
        <p className="mt-1 text-[12px] text-slate-500">No extension requests.</p>
      ) : (
        <ul className="mt-2 space-y-2">
          {requests.map((request, index) => (
            <li
              className="rounded-xl border border-slate-200 px-3 py-2 text-[12px]"
              key={`${request.requestedAtUtc}-${index}`}
            >
              <div className="flex flex-wrap items-center gap-2">
                <StatusBadge status={request.status} />
                <span className="text-[11px] text-slate-500">
                  Requested {formatDateTime(request.requestedAtUtc)}
                  {request.reviewedAtUtc
                    ? ` · decided ${formatDateTime(request.reviewedAtUtc)}`
                    : ''}
                </span>
              </div>
              <p className="mt-1">{request.reason}</p>
              {request.reviewerReason && (
                <p className="mt-0.5 text-[11px] text-slate-500">
                  Reviewer: {request.reviewerReason}
                </p>
              )}
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}

/** Shared read-only details body for both the admin and employee Completed pages. */
export function CompletedTaskDetailsBody({
  adminNote,
  archived,
  assignedEmployee,
  comments,
  commentStatus,
  completedAtUtc,
  completedByName,
  description,
  dueOn,
  extensionRequests,
  timerSegments,
  title,
  totalWorkedSeconds,
}: {
  adminNote: string | null
  archived: boolean
  assignedEmployee?: string | null
  comments: CompletedCommentLine[]
  commentStatus?: 'pending' | 'error'
  completedAtUtc: string
  completedByName: string | null
  description?: string | null
  dueOn: string | null
  extensionRequests: CompletedExtensionLine[]
  timerSegments?: CompletedTimerSegment[]
  title: string
  totalWorkedSeconds: number
}) {
  return (
    <div className="space-y-4 text-[13px] text-slate-600">
      <div>
        <p className="font-semibold text-ink">{title}</p>
        <CompletedTaskBadges archived={archived} />
        {description && <p className="mt-2 whitespace-pre-wrap text-[12px]">{description}</p>}
      </div>

      <dl className="grid gap-2 sm:grid-cols-2">
        {assignedEmployee && (
          <div>
            <dt className="text-[10px] font-semibold uppercase tracking-wide text-slate-400">
              Assigned employee
            </dt>
            <dd>{assignedEmployee}</dd>
          </div>
        )}
        <div>
          <dt className="text-[10px] font-semibold uppercase tracking-wide text-slate-400">
            Due date
          </dt>
          <dd>{dueOn ? formatShortDate(dueOn) : 'No due date'}</dd>
        </div>
        <div>
          <dt className="text-[10px] font-semibold uppercase tracking-wide text-slate-400">
            Completed at
          </dt>
          <dd>{formatDateTime(completedAtUtc)}</dd>
        </div>
        <div>
          <dt className="text-[10px] font-semibold uppercase tracking-wide text-slate-400">
            Completed by
          </dt>
          <dd>{completedByName ?? 'No admin recorded'}</dd>
        </div>
        <div>
          <dt className="text-[10px] font-semibold uppercase tracking-wide text-slate-400">
            Total tracked time
          </dt>
          <dd className="font-semibold tabular">{formatDuration(totalWorkedSeconds)}</dd>
        </div>
        <div className="sm:col-span-2">
          <dt className="text-[10px] font-semibold uppercase tracking-wide text-slate-400">
            Admin note
          </dt>
          <dd>{adminNote ?? 'None'}</dd>
        </div>
      </dl>

      <CompletedExtensionHistory requests={extensionRequests} />

      {timerSegments && (
        <div className="border-t border-slate-100 pt-3">
          <p className="flex items-center gap-1.5 text-[10px] font-semibold uppercase tracking-wide text-slate-400">
            <Timer aria-hidden="true" className="size-3.5" />
            Timer segments
          </p>
          {timerSegments.length === 0 ? (
            <p className="mt-1 text-[12px] text-slate-500">No timer segments recorded.</p>
          ) : (
            <ul className="mt-2 space-y-1.5">
              {timerSegments.map((segment, index) => (
                <li
                  className="flex flex-wrap items-center justify-between gap-2 rounded-lg border border-slate-200 px-3 py-2 text-[12px]"
                  key={`${segment.startedAtUtc}-${index}`}
                >
                  <span>
                    {formatDateTime(segment.startedAtUtc)}
                    {segment.endedAtUtc ? ` – ${formatDateTime(segment.endedAtUtc)}` : ' – in progress'}
                  </span>
                  <span className="font-semibold tabular">
                    {formatDuration(segment.durationSeconds)}
                  </span>
                </li>
              ))}
            </ul>
          )}
        </div>
      )}

      <div className="border-t border-slate-100 pt-3">
        <p className="flex items-center gap-1.5 text-[10px] font-semibold uppercase tracking-wide text-slate-400">
          <MessageSquare aria-hidden="true" className="size-3.5" />
          Comments
        </p>
        {commentStatus === 'pending' ? (
          <p className="mt-1 text-[12px] text-slate-500" role="status">
            Loading comments…
          </p>
        ) : commentStatus === 'error' ? (
          <p className="mt-1 text-[12px] text-red-700" role="alert">
            Comments could not be loaded.
          </p>
        ) : comments.length === 0 ? (
          <p className="mt-1 text-[12px] text-slate-500">No comments recorded.</p>
        ) : (
          <ul className="mt-1 space-y-1.5">
            {comments.map((comment, index) => (
              <li key={`${comment.createdAtUtc}-${index}`}>
                {comment.employeeName && (
                  <span className="font-semibold text-slate-700">{comment.employeeName}</span>
                )}{' '}
                <span className="text-[11px] text-slate-400">
                  {formatDateTime(comment.createdAtUtc)}
                </span>
                <p>{comment.commentText}</p>
              </li>
            ))}
          </ul>
        )}
      </div>
    </div>
  )
}
