import { cleanup, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { afterEach, describe, expect, it, vi } from 'vitest'
import {
  getBusinessSettingHistory,
  listBusinessSettings,
  updateBusinessSetting,
  type BusinessSetting,
} from '../../api/settings'
import BusinessSettings from './BusinessSettings'

vi.mock('../../api/settings', () => ({
  getBusinessSettingHistory: vi.fn(),
  listBusinessSettings: vi.fn(),
  updateBusinessSetting: vi.fn(),
}))

function setting(overrides: Partial<BusinessSetting> = {}): BusinessSetting {
  return {
    key: 'MISSING_SIGN_OUT_CUTOFF_MINUTES',
    description: 'Minutes past shift end before an open session is INCOMPLETE',
    activation: 'Live: read at run time by the dependent feature',
    value: '30',
    updatedBy: 9,
    updatedAtUtc: '2026-12-02T10:00:00',
    ...overrides,
  }
}

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <QueryClientProvider client={queryClient}>
      <BusinessSettings />
    </QueryClientProvider>,
  )
}

describe('business settings', () => {
  afterEach(cleanup)

  it('shows a loading state', () => {
    vi.mocked(listBusinessSettings).mockReturnValue(new Promise(() => {}))

    renderPage()

    expect(screen.getByText('Loading business settings…')).toBeInTheDocument()
  })

  it('shows an empty state', async () => {
    vi.mocked(listBusinessSettings).mockResolvedValue([])

    renderPage()

    expect(await screen.findByText('No settings')).toBeInTheDocument()
  })

  it('shows a retryable error', async () => {
    vi.mocked(listBusinessSettings).mockRejectedValue(new Error('offline'))

    renderPage()

    expect(await screen.findByText('Settings unavailable')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Try again' })).toBeInTheDocument()
  })

  it('marks property-driven settings, saves a typed value and shows history', async () => {
    const user = userEvent.setup()
    vi.mocked(listBusinessSettings).mockResolvedValue([
      setting({
        key: 'MISSING_SIGN_OUT_CUTOFF_MINUTES',
        description: 'Minutes past shift end before an open session is INCOMPLETE',
        activation: 'Live: read at run time by the dependent feature',
        value: '30',
      }),
      setting({
        key: 'SESSION_ABSOLUTE_TIMEOUT',
        activation: 'Property-driven, restart required: set AMS_SESSION_ABSOLUTE_TIMEOUT.',
        value: '"8h"',
      }),
      setting({
        key: 'WORK_REPORT_LOCK_TIME',
        activation: 'Live: read at run time by the dependent feature',
        value: '"18:00"',
      }),
    ])
    vi.mocked(updateBusinessSetting).mockResolvedValue(setting({ value: '45' }))
    vi.mocked(getBusinessSettingHistory).mockResolvedValue([
      {
        id: 1,
        versionLabel: 'v1',
        value: '{"SESSION_ABSOLUTE_TIMEOUT":"8h"}',
        effectiveFrom: '2026-12-01',
        createdBy: 9,
        createdAtUtc: '2026-12-01T10:00:00',
      },
    ])

    renderPage()

    expect(await screen.findByText('Restart required')).toBeInTheDocument()

    const editButtons = screen.getAllByRole('button', { name: 'Edit' })
    await user.click(editButtons[0])
    const value = screen.getByLabelText('Value')
    expect(value).toHaveAttribute('type', 'number')
    await user.clear(value)
    await user.type(value, '45')
    await user.type(screen.getByLabelText('Reason'), 'Owner approved the change')
    await user.click(screen.getByRole('button', { name: 'Save setting' }))

    await waitFor(() =>
      expect(updateBusinessSetting).toHaveBeenCalledWith('MISSING_SIGN_OUT_CUTOFF_MINUTES', {
        value: 45,
        reason: 'Owner approved the change',
      }),
    )

    await user.click(screen.getAllByRole('button', { name: 'Version history' })[0])
    expect(await screen.findByText('v1')).toBeInTheDocument()
  })

  it('validates a typed number before calling the server', async () => {
    const user = userEvent.setup()
    vi.mocked(listBusinessSettings).mockResolvedValue([setting({ value: '30' })])

    renderPage()

    await user.click(await screen.findByRole('button', { name: 'Edit' }))
    const value = screen.getByLabelText('Value')
    await user.clear(value)
    await user.type(value, '-5')
    await user.click(screen.getByRole('button', { name: 'Save setting' }))

    expect(await screen.findByText('Use a non-negative whole number.')).toBeInTheDocument()
    expect(updateBusinessSetting).not.toHaveBeenCalled()
  })

  it('uses a time editor for HH:mm settings', async () => {
    const user = userEvent.setup()
    vi.mocked(listBusinessSettings).mockResolvedValue([
      setting({ key: 'WORK_REPORT_LOCK_TIME', value: '"18:00"' }),
    ])

    renderPage()

    await user.click(await screen.findByRole('button', { name: 'Edit' }))
    expect(screen.getByLabelText('Value')).toHaveAttribute('type', 'time')
    expect(screen.getByLabelText('Value')).toHaveValue('18:00')
  })
})
