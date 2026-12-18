import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  CheckCircle2,
  ClipboardList,
  FileText,
  Plus,
  Save,
  Trash2,
} from 'lucide-react'
import { useEffect, useState } from 'react'
import {
  getTodayWorkReport,
  listMyWorkReports,
  saveTodayWorkReport,
  submitTodayWorkReport,
  type WorkReport as WorkReportModel,
  type WorkReportInput,
} from '../../api/workReports'
import { StatusBadge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardBody, CardHeader } from '../../components/ui/Card'
import { TextInput, TextareaField } from '../../components/ui/Form'
import { PageHeader } from '../../components/ui/PageHeader'
import { EmptyState, ErrorState, PageLoading } from '../../components/ui/States'
import { useToast } from '../../components/ui/Toast'
import { responseMessage } from '../../lib/errors'
import { formatDateTime, formatShortDate, formatWorkday } from '../../lib/format'

interface DraftItem {
  taskDescription: string
  projectName: string
  minutesSpent: string
}

function draftKey(summary: string, blockers: string, items: DraftItem[]): string {
  return JSON.stringify({
    summary,
    blockers,
    items: items.map((item) => ({
      taskDescription: item.taskDescription,
      projectName: item.projectName,
      minutesSpent: item.minutesSpent,
    })),
  })
}

function fromReport(report: WorkReportModel): { summary: string; blockers: string; items: DraftItem[] } {
  return {
    summary: report.summary ?? '',
    blockers: report.blockers ?? '',
    items: report.items.map((item) => ({
      taskDescription: item.taskDescription,
      projectName: item.projectName ?? '',
      minutesSpent: String(item.minutesSpent),
    })),
  }
}

function payload(summary: string, blockers: string, items: DraftItem[]): WorkReportInput {
  return {
    summary,
    blockers,
    items: items
      .filter((item) => item.taskDescription.trim())
      .map((item) => ({
        taskDescription: item.taskDescription.trim(),
        projectName: item.projectName.trim() || null,
        minutesSpent: Math.max(0, Number(item.minutesSpent) || 0),
      })),
  }
}

export default function WorkReport() {
  const queryClient = useQueryClient()
  const { toast } = useToast()
  const [summary, setSummary] = useState('')
  const [blockers, setBlockers] = useState('')
  const [items, setItems] = useState<DraftItem[]>([])
  const [loadedKey, setLoadedKey] = useState<string | null>(null)
  const [savedKey, setSavedKey] = useState('')

  const today = useQuery({
    queryKey: ['work-report', 'today'],
    queryFn: getTodayWorkReport,
  })
  const history = useQuery({
    queryKey: ['work-report', 'history'],
    queryFn: () => listMyWorkReports(),
  })

  const save = useMutation({
    mutationFn: (input: WorkReportInput & { key: string }) =>
      saveTodayWorkReport({
        summary: input.summary,
        blockers: input.blockers,
        items: input.items,
      }),
    onSuccess: (_saved, input) => {
      setSavedKey(input.key)
      void queryClient.invalidateQueries({ queryKey: ['work-report', 'history'] })
    },
  })

  const submit = useMutation({
    mutationFn: submitTodayWorkReport,
    onSuccess: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: ['work-report', 'today'] }),
        queryClient.invalidateQueries({ queryKey: ['work-report', 'history'] }),
      ])
      toast({
        title: 'Work report submitted',
        description: 'Your report is locked for the day unless an admin edits it with a reason.',
        tone: 'success',
      })
    },
    onError: (error: unknown) => {
      toast({
        title: 'Report could not be submitted',
        description: responseMessage(error, 'Add a summary and try again.'),
        tone: 'error',
      })
    },
  })

  // Adjusting state during render when the server document changes is the
  // documented React pattern and avoids a setState-in-effect render loop.
  const serverKey = today.data
    ? `${today.data.reportDate}:${today.data.status}:${today.data.id ?? 'new'}:${today.data.updatedAtUtc ?? ''}`
    : null
  if (today.data && serverKey !== loadedKey) {
    const draft = fromReport(today.data)
    setLoadedKey(serverKey)
    setSummary(draft.summary)
    setBlockers(draft.blockers)
    setItems(draft.items.length > 0 ? draft.items : [{ taskDescription: '', projectName: '', minutesSpent: '0' }])
    setSavedKey(draftKey(draft.summary, draft.blockers, draft.items))
  }

  const editable = today.data?.editable ?? false
  const key = draftKey(summary, blockers, items)

  useEffect(() => {
    if (!editable || key === savedKey) return
    const id = window.setTimeout(() => {
      save.mutate({ ...payload(summary, blockers, items), key })
    }, 800)
    return () => window.clearTimeout(id)
    // save.mutate is stable for the life of the mutation.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [blockers, editable, items, key, savedKey, summary])

  if (today.isPending) return <PageLoading label="Loading today’s work report…" />
  if (today.isError || !today.data) {
    return (
      <div>
        <PageHeader description="Your daily report of tasks, blockers and time." eyebrow="My work" title="Work report" />
        <ErrorState
          description="Today’s work report could not be loaded. Check your connection and try again."
          onRetry={() => void today.refetch()}
          title="Work report unavailable"
        />
      </div>
    )
  }

  return (
    <div>
      <PageHeader
        actions={
          <Button
            disabled={!editable || !summary.trim() || submit.isPending}
            icon={CheckCircle2}
            isLoading={submit.isPending}
            onClick={async () => {
              if (key !== savedKey) {
                try {
                  await save.mutateAsync({ ...payload(summary, blockers, items), key })
                } catch {
                  return
                }
              }
              submit.mutate()
            }}
            variant="primary"
          >
            Submit report
          </Button>
        }
        description="Drafts save automatically. Submitting locks the report for the day; an administrator can still edit it with a recorded reason."
        eyebrow="My work"
        meta={
          <>
            <StatusBadge status={today.data.status} />
            {!editable && <span className="text-xs font-medium text-slate-500">Locked</span>}
            <span className="inline-flex items-center gap-1.5 rounded-full border border-slate-200 bg-white px-2.5 py-0.5 text-xs font-medium text-slate-500">
              {formatWorkday(today.data.reportDate)}
            </span>
          </>
        }
        title="Work report"
      />

      <div className="grid gap-5 xl:grid-cols-[minmax(0,1.25fr)_minmax(0,0.75fr)]">
        <Card>
          <CardHeader
            action={
              <span className="inline-flex items-center gap-1.5 text-[11px] font-medium text-slate-500">
                {save.isPending ? (
                  <>
                    <Save aria-hidden="true" className="size-3.5 animate-pulse" />
                    Saving…
                  </>
                ) : key === savedKey ? (
                  <>
                    <CheckCircle2 aria-hidden="true" className="size-3.5 text-emerald-500" />
                    Saved
                  </>
                ) : (
                  'Unsaved changes'
                )}
              </span>
            }
            description="Summary, blockers and the tasks you spent time on."
            icon={FileText}
            title="Today’s report"
          />
          <CardBody className="space-y-4">
            {!editable && (
              <p className="rounded-lg border border-sky-200 bg-sky-50 px-3.5 py-2.5 text-[13px] text-sky-800">
                This report is submitted or locked for today. Ask an administrator if it needs a
                correction.
              </p>
            )}
            <TextareaField
              disabled={!editable}
              id="work-report-summary"
              label="Summary"
              onChange={(event) => setSummary(event.target.value)}
              placeholder="What did you work on today?"
              required
              value={summary}
            />
            <TextareaField
              disabled={!editable}
              id="work-report-blockers"
              label="Blockers"
              onChange={(event) => setBlockers(event.target.value)}
              placeholder="Anything that slowed you down (optional)"
              value={blockers}
            />

            <div>
              <div className="mb-2 flex items-center justify-between gap-3">
                <p className="text-[13px] font-semibold text-slate-700">Tasks</p>
                <Button
                  disabled={!editable}
                  icon={Plus}
                  onClick={() =>
                    setItems([...items, { taskDescription: '', projectName: '', minutesSpent: '0' }])
                  }
                  size="sm"
                  variant="secondary"
                >
                  Add task
                </Button>
              </div>
              <div className="space-y-3">
                {items.map((item, index) => (
                  <div className="rounded-xl border border-slate-200 p-3" key={index}>
                    <div className="grid gap-3 sm:grid-cols-[minmax(0,1fr)_10rem_7rem_auto]">
                      <TextInput
                        disabled={!editable}
                        id={`work-report-task-${index}`}
                        label="Task"
                        onChange={(event) => {
                          const next = [...items]
                          next[index] = { ...item, taskDescription: event.target.value }
                          setItems(next)
                        }}
                        value={item.taskDescription}
                      />
                      <TextInput
                        disabled={!editable}
                        id={`work-report-project-${index}`}
                        label="Project"
                        onChange={(event) => {
                          const next = [...items]
                          next[index] = { ...item, projectName: event.target.value }
                          setItems(next)
                        }}
                        value={item.projectName}
                      />
                      <TextInput
                        disabled={!editable}
                        id={`work-report-minutes-${index}`}
                        label="Minutes"
                        min={0}
                        onChange={(event) => {
                          const next = [...items]
                          next[index] = { ...item, minutesSpent: event.target.value }
                          setItems(next)
                        }}
                        type="number"
                        value={item.minutesSpent}
                      />
                      <div className="flex items-end">
                        <Button
                          aria-label={`Remove task ${index + 1}`}
                          disabled={!editable || items.length === 1}
                          icon={Trash2}
                          onClick={() => setItems(items.filter((_, itemIndex) => itemIndex !== index))}
                          size="icon-sm"
                          variant="ghost"
                        >
                          <span className="sr-only">Remove</span>
                        </Button>
                      </div>
                    </div>
                  </div>
                ))}
              </div>
            </div>

            {save.isError && (
              <p className="rounded-lg border border-red-200 bg-red-50 px-3.5 py-2.5 text-sm text-red-700" role="alert">
                Draft could not be saved: {responseMessage(save.error, 'Try again in a moment.')}
              </p>
            )}
          </CardBody>
        </Card>

        <Card>
          <CardHeader
            description="Your submitted and draft reports, newest first."
            icon={ClipboardList}
            title="History"
          />
          <CardBody className="space-y-2">
            {history.isPending ? (
              <p className="py-4 text-center text-sm text-muted" role="status">
                Loading report history…
              </p>
            ) : history.isError ? (
              <ErrorState
                description="Report history could not be loaded."
                onRetry={() => void history.refetch()}
                title="History unavailable"
              />
            ) : (history.data?.content.length ?? 0) === 0 ? (
              <EmptyState
                description="Submit today’s report and it will appear here."
                icon={ClipboardList}
                title="No reports yet"
              />
            ) : (
              history.data?.content.map((report) => (
                <div className="rounded-xl border border-slate-100 px-3.5 py-3" key={report.id ?? report.reportDate}>
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <p className="text-[13px] font-semibold text-ink">{formatShortDate(report.reportDate)}</p>
                    <StatusBadge status={report.status} />
                  </div>
                  <p className="mt-1 line-clamp-2 text-[12px] leading-5 text-slate-600">
                    {report.summary || 'No summary.'}
                  </p>
                  <p className="mt-1 text-[11px] text-slate-400">
                    {report.items.length} task{report.items.length === 1 ? '' : 's'} ·{' '}
                    {report.updatedAtUtc ? formatDateTime(report.updatedAtUtc) : 'not saved'}
                  </p>
                </div>
              ))
            )}
          </CardBody>
        </Card>
      </div>
    </div>
  )
}

