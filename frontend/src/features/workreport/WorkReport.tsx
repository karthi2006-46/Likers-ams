import { useMutation, useQuery } from '@tanstack/react-query'
import { CheckCircle2, FileText, Plus, Send, Trash2 } from 'lucide-react'
import { useEffect, useRef, useState } from 'react'
import {
  getTrackedTasks,
  sendEmployeeWorkReport,
  workReportDraftKey,
  type WorkReportItemStatus,
  type WorkReportSendItem,
} from '../../api/workReports'
import { Button } from '../../components/ui/Button'
import { Card, CardBody, CardHeader } from '../../components/ui/Card'
import { TextInput, TextareaField } from '../../components/ui/Form'
import { ConfirmationDialog } from '../../components/ui/Modal'
import { PageHeader } from '../../components/ui/PageHeader'
import { ErrorState, PageLoading } from '../../components/ui/States'
import { responseMessage } from '../../lib/errors'
import WorkReportHistory from './WorkReportHistory'

function newClientToken(): string {
  if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
    return crypto.randomUUID()
  }
  return `wr-${Date.now()}-${Math.random().toString(36).slice(2)}`
}

interface DraftItem {
  title: string
  project: string
  priority: string
  systemStatus: string
  minutes: string
  note: string
  status: WorkReportItemStatus | ''
}

interface Draft {
  reportDate: string
  summary: string
  tomorrowPlan: string
  items: DraftItem[]
}

const STATUS_OPTIONS: Array<{ value: WorkReportItemStatus; label: string }> = [
  { value: 'COMPLETED', label: 'Completed' },
  { value: 'IN_PROGRESS', label: 'In progress' },
  { value: 'NOT_STARTED', label: 'Not started' },
  { value: 'BLOCKED', label: 'Blocked' },
]

const emptyItem = (): DraftItem => ({
  title: '',
  project: '',
  priority: '',
  systemStatus: '',
  minutes: '',
  note: '',
  status: '',
})

const emptyDraft = (reportDate = ''): Draft => ({
  reportDate,
  summary: '',
  tomorrowPlan: '',
  items: [],
})

function readDraft(key: string): Draft {
  try {
    const raw = sessionStorage.getItem(key)
    if (!raw) return emptyDraft()
    const parsed = JSON.parse(raw) as Partial<Draft>
    return {
      reportDate: typeof parsed.reportDate === 'string' ? parsed.reportDate : '',
      summary: typeof parsed.summary === 'string' ? parsed.summary : '',
      tomorrowPlan: typeof parsed.tomorrowPlan === 'string' ? parsed.tomorrowPlan : '',
      items: Array.isArray(parsed.items)
        ? parsed.items.map((item) => ({
            title: String(item?.title ?? ''),
            project: String(item?.project ?? ''),
            priority: String(item?.priority ?? ''),
            systemStatus: String(item?.systemStatus ?? ''),
            minutes: String(item?.minutes ?? ''),
            note: String(item?.note ?? ''),
            status: STATUS_OPTIONS.some((option) => option.value === item?.status)
              ? item.status as WorkReportItemStatus
              : '',
          }))
        : [],
    }
  } catch {
    return emptyDraft()
  }
}

function NewWorkReportForm({ loginId }: { loginId: string }) {
  const draftKey = workReportDraftKey(loginId)
  const [draft, setDraft] = useState<Draft>(() => readDraft(draftKey))
  const [clientToken, setClientToken] = useState(() => newClientToken())
  const [confirmOpen, setConfirmOpen] = useState(false)
  const [sendError, setSendError] = useState<string | null>(null)
  const [sentNotice, setSentNotice] = useState(false)
  const [sendWarning, setSendWarning] = useState<string | null>(null)
  const prefilledFor = useRef<string | null>(null)

  const tracked = useQuery({
    queryKey: ['employee-work-report', 'tracked', draft.reportDate || 'today'],
    queryFn: () => getTrackedTasks(draft.reportDate || undefined),
  })

  useEffect(() => {
    try {
      if (!draft.summary && !draft.tomorrowPlan && draft.items.length === 0) {
        sessionStorage.removeItem(draftKey)
      } else {
        sessionStorage.setItem(draftKey, JSON.stringify(draft))
      }
    } catch {
      // Draft stays in memory when sessionStorage is unavailable.
    }
  }, [draft, draftKey])

  useEffect(() => {
    if (!tracked.data) return
    const key = `${tracked.data.reportDate}:${draftKey}`
    if (prefilledFor.current === key) return
    prefilledFor.current = key
    setDraft((current) => {
      if (current.reportDate && current.reportDate !== tracked.data!.reportDate) return current
      if (current.items.length > 0) return current
      return {
        ...current,
        items: tracked.data!.tasks.map((task) => ({
          title: task.title,
          project: task.project ?? '',
          priority: task.priority ?? '',
          systemStatus: task.systemStatus ?? '',
          minutes: String(task.minutes),
          note: '',
          status: '',
        })),
      }
    })
  }, [tracked.data, draftKey])

  const send = useMutation({
    mutationFn: () =>
      sendEmployeeWorkReport({
        reportDate: draft.reportDate || tracked.data?.reportDate || undefined,
        clientToken,
        summary: draft.summary,
        tomorrowPlan: draft.tomorrowPlan,
        items: draft.items
          .filter((item) => item.title.trim())
          .map((item): WorkReportSendItem => ({
            title: item.title.trim(),
            project: item.project.trim() || null,
            priority: item.priority.trim() || null,
            minutes: Math.max(0, Number(item.minutes) || 0),
            note: item.note.trim() || null,
            status: item.status as WorkReportItemStatus,
          })),
      }),
    onSuccess: (result) => {
      try {
        sessionStorage.removeItem(draftKey)
      } catch {
        // Nothing to clear when storage is unavailable.
      }
      setDraft(emptyDraft(tracked.data?.today ?? ''))
      setClientToken(newClientToken())
      prefilledFor.current = null
      setConfirmOpen(false)
      setSendError(null)
      setSentNotice(true)
      setSendWarning(result.warning)
    },
    onError: (error: unknown) => {
      setConfirmOpen(false)
      setSendError(responseMessage(error, 'Report could not be sent. Please retry.'))
    },
  })

  function updateItem(index: number, patch: Partial<DraftItem>) {
    setDraft((current) => ({
      ...current,
      items: current.items.map((item, i) => (i === index ? { ...item, ...patch } : item)),
    }))
  }

  function removeItem(index: number) {
    setDraft((current) => ({
      ...current,
      items: current.items.filter((_, i) => i !== index),
    }))
  }

  function addItem() {
    setDraft((current) => ({
      ...current,
      items: [...current.items, emptyItem()],
    }))
  }

  if (tracked.isLoading) return <PageLoading label="Loading work report…" />
  if (tracked.isError) {
    return (
      <ErrorState
        title="Tracked tasks could not be loaded"
        description="Check your connection and try again."
        onRetry={() => void tracked.refetch()}
      />
    )
  }

  const today = tracked.data?.today ?? ''
  const missingStatus = draft.items.some((item) => item.status === '')

  return (
    <div className="space-y-6">
      {sentNotice && (
        <div
          className="flex items-center gap-2 rounded-xl border border-emerald-200 bg-emerald-50 px-4 py-3 text-sm font-medium text-emerald-800"
          role="status"
        >
          <CheckCircle2 aria-hidden="true" className="size-4 shrink-0" />
          Report sent to the company mailbox
        </div>
      )}

      {sendWarning && (
        <div className="rounded-xl border border-amber-200 bg-amber-50 px-4 py-3 text-sm text-amber-800" role="status">
          {sendWarning}
        </div>
      )}

      {sendError && (
        <ErrorState
          title="Report could not be sent"
          description={sendError}
          onRetry={() => send.mutate()}
          retryLabel="Retry"
        />
      )}

      <Card>
        <CardHeader title="Daily report" description="Your draft stays in this browser until it is sent." />
        <CardBody>
          <form
            className="space-y-5"
            onSubmit={(event) => {
              event.preventDefault()
              setSendError(null)
              setSentNotice(false)
              setSendWarning(null)
              setConfirmOpen(true)
            }}
          >
            <TextInput
              id="work-report-date"
              label="Report date"
              type="date"
              required
              value={draft.reportDate || today}
              max={today}
              onChange={(event) =>
                setDraft((current) => ({ ...current, reportDate: event.target.value }))
              }
            />

            <TextareaField
              id="work-report-summary"
              label="Summary"
              required
              rows={5}
              maxLength={2000}
              placeholder="What did you work on today?"
              value={draft.summary}
              onChange={(event) =>
                setDraft((current) => ({ ...current, summary: event.target.value }))
              }
            />

            <div className="space-y-3">
              <div className="flex items-center justify-between gap-3">
                <div>
                  <h3 className="text-sm font-semibold text-ink">Report items</h3>
                  <p className="text-xs text-muted">
                    Prefilled from your tracked task time. Choose a status for each item.
                  </p>
                </div>
                <Button onClick={addItem} size="sm" type="button" variant="secondary">
                  <Plus aria-hidden="true" className="size-4" />
                  Add item
                </Button>
              </div>

              {draft.items.length === 0 ? (
                <p className="rounded-lg border border-dashed border-slate-200 px-4 py-6 text-center text-sm text-muted">
                  No items for this day. Add one if you want to list specific work.
                </p>
              ) : (
                <div className="space-y-3">
                  {draft.items.map((item, index) => (
                    <div
                      className="rounded-xl border border-slate-200 bg-slate-50/60 p-3"
                      key={index}
                    >
                      <div className="grid gap-3 sm:grid-cols-[1fr_120px_auto] sm:items-end">
                        <TextInput
                          id={`work-report-item-title-${index}`}
                          label={`Task ${index + 1}`}
                          maxLength={240}
                          value={item.title}
                          onChange={(event) => updateItem(index, { title: event.target.value })}
                        />
                        <TextInput
                          id={`work-report-item-minutes-${index}`}
                          label="Minutes"
                          type="number"
                          min={0}
                          max={1440}
                          value={item.minutes}
                          onChange={(event) => updateItem(index, { minutes: event.target.value })}
                        />
                        <Button
                          aria-label={`Remove item ${index + 1}`}
                          onClick={() => removeItem(index)}
                          size="icon"
                          type="button"
                          variant="ghost"
                        >
                          <Trash2 aria-hidden="true" className="size-4" />
                        </Button>
                      </div>
                      {(item.systemStatus || item.project || item.priority) && (
                        <p className="mt-2 text-xs text-muted">
                          System status: {item.systemStatus || 'Not tracked'}
                          {item.project ? ` · ${item.project}` : ''}
                          {item.priority ? ` · ${item.priority}` : ''}
                        </p>
                      )}
                      <fieldset className="mt-3">
                        <legend className="text-[13px] font-medium text-slate-700">
                          Status for task {index + 1}
                        </legend>
                        <div className="mt-1.5 flex flex-wrap gap-x-4 gap-y-2">
                          {STATUS_OPTIONS.map((option, optionIndex) => (
                            <label
                              className="inline-flex items-center gap-1.5 text-sm text-ink"
                              htmlFor={`work-report-status-${index}-${option.value}`}
                              key={option.value}
                            >
                              <input
                                checked={item.status === option.value}
                                id={`work-report-status-${index}-${option.value}`}
                                name={`work-report-status-${index}`}
                                onChange={() => updateItem(index, { status: option.value })}
                                required={optionIndex === 0}
                                type="radio"
                                value={option.value}
                              />
                              {option.label}
                            </label>
                          ))}
                        </div>
                      </fieldset>
                      <div className="mt-3">
                        <TextInput
                          id={`work-report-item-note-${index}`}
                          label="Note (optional)"
                          maxLength={1000}
                          value={item.note}
                          onChange={(event) => updateItem(index, { note: event.target.value })}
                        />
                      </div>
                    </div>
                  ))}
                </div>
              )}
            </div>

            <TextareaField
              id="work-report-tomorrow"
              label="Tomorrow's plan / follow-up"
              rows={3}
              maxLength={2000}
              placeholder="Optional plan or follow-up for the next working day"
              value={draft.tomorrowPlan}
              onChange={(event) =>
                setDraft((current) => ({ ...current, tomorrowPlan: event.target.value }))
              }
            />

            <div className="flex justify-end">
              <Button
                disabled={send.isPending || !draft.summary.trim() || missingStatus}
                type="submit"
              >
                <Send aria-hidden="true" className="size-4" />
                Send report
              </Button>
            </div>
          </form>
        </CardBody>
      </Card>

      <ConfirmationDialog
        confirmLabel="Send report"
        description="The report is emailed to the company mailbox and a copy is saved to your history."
        isLoading={send.isPending}
        onClose={() => setConfirmOpen(false)}
        onConfirm={() => send.mutate()}
        open={confirmOpen}
        title="Send your work report?"
        tone="primary"
      >
        <p className="flex items-center gap-2 text-sm text-muted">
          <FileText aria-hidden="true" className="size-4" />
          You can resend the same day if needed.
        </p>
      </ConfirmationDialog>
    </div>
  )
}

export default function WorkReport({ loginId = 'employee' }: { loginId?: string }) {
  const [tab, setTab] = useState<'new' | 'history'>('new')

  return (
    <div className="space-y-6">
      <PageHeader
        title="Work report"
        description="Send your daily work report and review copies of reports you have sent."
      />
      <div aria-label="Work report sections" className="flex gap-2 border-b border-slate-200 pb-2" role="tablist">
        <button
          aria-selected={tab === 'new'}
          className={`min-h-9 rounded-lg px-4 text-sm font-semibold transition ${
            tab === 'new'
              ? 'bg-brand-600 text-white shadow-sm'
              : 'text-slate-600 hover:bg-slate-100'
          }`}
          onClick={() => setTab('new')}
          role="tab"
          type="button"
        >
          New report
        </button>
        <button
          aria-selected={tab === 'history'}
          className={`min-h-9 rounded-lg px-4 text-sm font-semibold transition ${
            tab === 'history'
              ? 'bg-brand-600 text-white shadow-sm'
              : 'text-slate-600 hover:bg-slate-100'
          }`}
          onClick={() => setTab('history')}
          role="tab"
          type="button"
        >
          History
        </button>
      </div>
      {tab === 'new' ? <NewWorkReportForm loginId={loginId} /> : <WorkReportHistory />}
    </div>
  )
}
