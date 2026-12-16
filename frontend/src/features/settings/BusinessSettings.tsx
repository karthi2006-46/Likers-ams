import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query'
import {
  Clock3,
  History,
  Pencil,
  Settings2,
  ShieldCheck,
} from 'lucide-react'
import { useState } from 'react'
import {
  getBusinessSettingHistory,
  listBusinessSettings,
  updateBusinessSetting,
  type BusinessSetting,
} from '../../api/settings'
import { Badge } from '../../components/ui/Badge'
import { Button } from '../../components/ui/Button'
import { Card, CardBody, CardHeader } from '../../components/ui/Card'
import { TextInput, TextareaField, TimeField, SelectField } from '../../components/ui/Form'
import { Modal } from '../../components/ui/Modal'
import { PageHeader } from '../../components/ui/PageHeader'
import { EmptyState, ErrorState, PageLoading } from '../../components/ui/States'
import { useToast } from '../../components/ui/Toast'
import { responseMessage } from '../../lib/errors'
import { formatDateTime, humanize } from '../../lib/format'

function isPropertyDriven(setting: BusinessSetting): boolean {
  return setting.activation.toLowerCase().includes('property-driven')
}

type EditorKind = 'number' | 'time' | 'boolean' | 'text'

const NUMBER_KEYS = new Set([
  'MISSING_SIGN_OUT_CUTOFF_MINUTES',
  'MISSING_SIGN_OUT_REMINDER_MINUTES',
  'UNFINISHED_BREAK_REMINDER_MINUTES',
])
const TIME_KEYS = new Set([
  'WORK_REPORT_LOCK_TIME',
  'WORK_REPORT_REMINDER_TIME',
  'WORK_REPORT_DIGEST_TIME',
])

function editorKind(setting: BusinessSetting): EditorKind {
  if (NUMBER_KEYS.has(setting.key)) return 'number'
  if (TIME_KEYS.has(setting.key)) return 'time'
  if (setting.value === 'true' || setting.value === 'false') return 'boolean'
  return 'text'
}

/** Stored values are JSON; show text/number/boolean without the JSON wrapper. */
function rawValue(setting: BusinessSetting): string {
  if (setting.value == null) return ''
  try {
    const parsed = JSON.parse(setting.value) as unknown
    if (typeof parsed === 'string' || typeof parsed === 'number' || typeof parsed === 'boolean') {
      return String(parsed)
    }
  } catch {
    // Keep the raw value when it is not valid JSON.
  }
  return setting.value
}

function displayValue(setting: BusinessSetting): string {
  const value = rawValue(setting)
  return value === '' ? 'Not configured' : value
}

function validateValue(kind: EditorKind, raw: string): string | null {
  if (kind === 'number' && !/^\d+$/.test(raw.trim())) {
    return 'Use a non-negative whole number.'
  }
  if (kind === 'time' && !/^([01]\d|2[0-3]):[0-5]\d$/.test(raw.trim())) {
    return 'Use a time such as 18:00.'
  }
  return null
}

function toApiValue(kind: EditorKind, raw: string): unknown {
  if (kind === 'number') return Number(raw)
  if (kind === 'boolean') return raw === 'true'
  if (kind === 'time') return raw
  const trimmed = raw.trim()
  if (trimmed === '') return null
  try {
    return JSON.parse(trimmed)
  } catch {
    return raw
  }
}

export default function BusinessSettings() {
  const queryClient = useQueryClient()
  const { toast } = useToast()
  const [editing, setEditing] = useState<BusinessSetting | null>(null)
  const [historyKey, setHistoryKey] = useState<string | null>(null)
  const [value, setValue] = useState('')
  const [reason, setReason] = useState('')
  const [formError, setFormError] = useState<string | null>(null)
  const [valueError, setValueError] = useState<string | null>(null)
  const editingKind = editing ? editorKind(editing) : 'text'

  const settings = useQuery({
    queryKey: ['business-settings'],
    queryFn: listBusinessSettings,
  })
  const history = useQuery({
    queryKey: ['business-settings', 'history', historyKey],
    queryFn: () => getBusinessSettingHistory(historyKey!),
    enabled: historyKey != null,
  })
  const update = useMutation({
    mutationFn: () =>
      updateBusinessSetting(editing!.key, {
        value: toApiValue(editingKind, value),
        reason: reason.trim() || null,
      }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['business-settings'] })
      setEditing(null)
      setReason('')
      setFormError(null)
      toast({ title: 'Setting saved', description: 'The change is recorded in the policy history.', tone: 'success' })
    },
    onError: (error: unknown) => {
      setFormError(responseMessage(error, 'The setting could not be saved.'))
    },
  })

  if (settings.isPending) return <PageLoading label="Loading business settings…" />

  if (settings.isError) {
    return (
      <div>
        <PageHeader
          description="Policy values that are not hard-coded in the application."
          eyebrow="Administration"
          title="Business settings"
        />
        <ErrorState
          description="Business settings could not be loaded. Check your connection and try again."
          onRetry={() => void settings.refetch()}
          title="Settings unavailable"
        />
      </div>
    )
  }

  const values = settings.data ?? []
  const propertyDriven = values.filter(isPropertyDriven).length

  return (
    <div>
      <PageHeader
        description="Every pending policy value in one place. Changes are versioned and audited with your reason."
        eyebrow="Administration"
        meta={
          <>
            <Badge tone="brand">{values.length} settings</Badge>
            {propertyDriven > 0 && <Badge tone="warning">{propertyDriven} need a restart</Badge>}
          </>
        }
        title="Business settings"
      />

      {values.length === 0 ? (
        <Card>
          <EmptyState
            description="Policy values will appear here once the server exposes them."
            icon={Settings2}
            title="No settings"
          />
        </Card>
      ) : (
        <div className="grid gap-4 lg:grid-cols-2">
          {values.map((setting) => (
            <Card key={setting.key}>
              <CardHeader
                action={
                  isPropertyDriven(setting) ? (
                    <Badge tone="warning">Restart required</Badge>
                  ) : (
                    <Badge tone="success">Live</Badge>
                  )
                }
                description={setting.description}
                icon={Settings2}
                title={humanize(setting.key)}
              />
              <CardBody className="space-y-3">
                <div className="rounded-xl border border-slate-200 bg-slate-50/70 px-3.5 py-2.5">
                  <p className="text-[10px] font-semibold uppercase tracking-[0.08em] text-slate-500">
                    Current value
                  </p>
                  <p className="mt-1 break-words text-[13px] font-semibold text-ink tabular">
                    {displayValue(setting)}
                  </p>
                </div>
                <p className="flex items-start gap-2 text-[11px] leading-5 text-slate-500">
                  {isPropertyDriven(setting) ? (
                    <ShieldCheck aria-hidden="true" className="mt-0.5 size-3.5 shrink-0 text-amber-500" />
                  ) : (
                    <Clock3 aria-hidden="true" className="mt-0.5 size-3.5 shrink-0 text-slate-400" />
                  )}
                  {setting.activation}
                </p>
                <p className="text-[11px] text-slate-400">
                  {setting.updatedAtUtc
                    ? `Updated ${formatDateTime(setting.updatedAtUtc)}${setting.updatedBy ? ` by #${setting.updatedBy}` : ''}`
                    : 'Never updated'}
                </p>
                <div className="flex flex-wrap gap-2">
                  <Button
                    icon={Pencil}
                    onClick={() => {
                      setEditing(setting)
                      setValue(rawValue(setting))
                      setReason('')
                      setFormError(null)
                      setValueError(null)
                    }}
                    size="sm"
                  >
                    Edit
                  </Button>
                  <Button
                    icon={History}
                    onClick={() => setHistoryKey(setting.key)}
                    size="sm"
                    variant="ghost"
                  >
                    Version history
                  </Button>
                </div>
              </CardBody>
            </Card>
          ))}
        </div>
      )}

      <Modal
        description={editing ? editing.description : undefined}
        footer={
          <>
            <Button onClick={() => setEditing(null)} variant="secondary">
              Close
            </Button>
            <Button
              isLoading={update.isPending}
              onClick={() => {
                const message = validateValue(editingKind, value)
                setValueError(message)
                if (message) return
                update.mutate()
              }}
              variant="primary"
            >
              Save setting
            </Button>
          </>
        }
        onClose={() => setEditing(null)}
        open={editing !== null}
        size="md"
        title={editing ? `Edit ${humanize(editing.key)}` : 'Edit setting'}
      >
        {editing && (
          <div className="space-y-4">
            {editingKind === 'number' && (
              <TextInput
                error={valueError ?? undefined}
                hint="Whole minutes or another non-negative number."
                id="setting-value"
                label="Value"
                min={0}
                onChange={(event) => setValue(event.target.value)}
                step={1}
                type="number"
                value={value}
              />
            )}
            {editingKind === 'time' && (
              <TimeField
                error={valueError ?? undefined}
                hint="Company timezone (Asia/Kolkata)."
                id="setting-value"
                label="Value"
                onChange={(event) => setValue(event.target.value)}
                value={value}
              />
            )}
            {editingKind === 'boolean' && (
              <SelectField
                error={valueError ?? undefined}
                id="setting-value"
                label="Value"
                onChange={(event) => setValue(event.target.value)}
                value={value}
              >
                <option value="true">Enabled</option>
                <option value="false">Disabled</option>
              </SelectField>
            )}
            {editingKind === 'text' && (
              <TextInput
                error={valueError ?? undefined}
                hint="Numbers, true/false and JSON values are stored as typed. Plain text is stored as text."
                id="setting-value"
                label="Value"
                onChange={(event) => setValue(event.target.value)}
                value={value}
              />
            )}
            <TextareaField
              id="setting-reason"
              label="Reason"
              onChange={(event) => setReason(event.target.value)}
              placeholder="Why is this policy value changing?"
              value={reason}
            />
            {formError && (
              <p className="rounded-lg border border-red-200 bg-red-50 px-3.5 py-2.5 text-sm text-red-700" role="alert">
                {formError}
              </p>
            )}
          </div>
        )}
      </Modal>

      <Modal
        description={historyKey ? humanize(historyKey) : undefined}
        onClose={() => setHistoryKey(null)}
        open={historyKey !== null}
        size="lg"
        title="Policy version history"
      >
        {history.isPending ? (
          <p className="py-4 text-center text-sm text-muted" role="status">
            Loading history…
          </p>
        ) : history.isError ? (
          <ErrorState
            description="Version history could not be loaded."
            onRetry={() => void history.refetch()}
            title="History unavailable"
          />
        ) : (history.data?.length ?? 0) === 0 ? (
          <EmptyState
            description="No version has been recorded for this setting yet."
            icon={History}
            title="No history"
          />
        ) : (
          <ol className="space-y-3">
            {history.data?.map((version) => (
              <li className="rounded-xl border border-slate-200 px-4 py-3" key={version.id}>
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <p className="text-[13px] font-semibold text-ink">{version.versionLabel}</p>
                  <span className="text-[11px] text-slate-500">
                    Effective {version.effectiveFrom} · {formatDateTime(version.createdAtUtc)}
                  </span>
                </div>
                <pre className="mt-2 overflow-x-auto rounded-lg bg-slate-50 px-3 py-2 text-[11px] leading-5 text-slate-700">
                  {version.value}
                </pre>
              </li>
            ))}
          </ol>
        )}
      </Modal>
    </div>
  )
}
