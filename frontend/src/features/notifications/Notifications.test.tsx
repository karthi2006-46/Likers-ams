import { cleanup, render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { afterEach, describe, expect, it, vi } from 'vitest'
import {
  getUnreadNotificationCount,
  listNotificationPreferences,
  listNotifications,
  markAllNotificationsRead,
  markNotificationRead,
  updateNotificationPreference,
  type NotificationItem,
} from '../../api/notifications'
import Notifications from './Notifications'

vi.mock('../../api/notifications', () => ({
  getUnreadNotificationCount: vi.fn(),
  listNotificationPreferences: vi.fn(),
  listNotifications: vi.fn(),
  markAllNotificationsRead: vi.fn(),
  markNotificationRead: vi.fn(),
  updateNotificationPreference: vi.fn(),
}))

function item(overrides: Partial<NotificationItem> = {}): NotificationItem {
  return {
    id: 12,
    category: 'LEAVE_SCHEDULED',
    title: 'Leave scheduled',
    message: 'Your leave is scheduled.',
    createdAtUtc: '2026-12-05T10:00:00',
    readAtUtc: null,
    ...overrides,
  }
}

function page<T>(content: T[]) {
  return { content, page: 0, size: 50, totalElements: content.length, totalPages: 1 }
}

function renderPage() {
  const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
  return render(
    <QueryClientProvider client={queryClient}>
      <Notifications />
    </QueryClientProvider>,
  )
}

describe('notifications', () => {
  afterEach(cleanup)

  it('shows a loading state', () => {
    vi.mocked(listNotifications).mockReturnValue(new Promise(() => {}))
    vi.mocked(getUnreadNotificationCount).mockResolvedValue(0)
    vi.mocked(listNotificationPreferences).mockResolvedValue([])

    renderPage()

    expect(screen.getByText('Loading notifications…')).toBeInTheDocument()
  })

  it('shows empty notifications and preferences', async () => {
    vi.mocked(listNotifications).mockResolvedValue(page([]))
    vi.mocked(getUnreadNotificationCount).mockResolvedValue(0)
    vi.mocked(listNotificationPreferences).mockResolvedValue([])

    renderPage()

    expect(await screen.findByText('You have no notifications')).toBeInTheDocument()
    expect(await screen.findByText('No preferences')).toBeInTheDocument()
  })

  it('shows a retryable error', async () => {
    vi.mocked(listNotifications).mockRejectedValue(new Error('offline'))
    vi.mocked(getUnreadNotificationCount).mockResolvedValue(0)
    vi.mocked(listNotificationPreferences).mockResolvedValue([])

    renderPage()

    expect(await screen.findByText('Notifications unavailable')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Retry' })).toBeInTheDocument()
  })

  it('marks one read, marks all read and toggles a preference', async () => {
    const user = userEvent.setup()
    vi.mocked(listNotifications).mockResolvedValue(page([item()]))
    vi.mocked(getUnreadNotificationCount).mockResolvedValue(1)
    vi.mocked(listNotificationPreferences).mockResolvedValue([
      {
        category: 'ATTENDANCE',
        channel: 'IN_APP',
        enabled: true,
        critical: true,
      },
      {
        category: 'TASK',
        channel: 'IN_APP',
        enabled: false,
        critical: false,
      },
    ])
    vi.mocked(markNotificationRead).mockResolvedValue(item({ readAtUtc: '2026-12-05T11:00:00' }))
    vi.mocked(markAllNotificationsRead).mockResolvedValue(1)
    vi.mocked(updateNotificationPreference).mockResolvedValue({
      category: 'TASK',
      channel: 'IN_APP',
      enabled: true,
      critical: false,
    })

    renderPage()

    await user.click(await screen.findByRole('button', { name: 'Mark as read' }))
    await waitFor(() => expect(markNotificationRead).toHaveBeenCalledWith(12, expect.anything()))

    await user.click(screen.getByRole('button', { name: 'Mark all read' }))
    await waitFor(() => expect(markAllNotificationsRead).toHaveBeenCalled())

    const checkboxes = screen.getAllByRole('checkbox')
    expect(checkboxes[0]).toBeDisabled()
    await user.click(checkboxes[1])
    await waitFor(() =>
      expect(updateNotificationPreference).toHaveBeenCalledWith(
        {
          category: 'TASK',
          channel: 'IN_APP',
          enabled: true,
        },
        expect.anything(),
      ),
    )
  })

  it('does not show an email preference toggle anywhere', async () => {
    vi.mocked(listNotifications).mockResolvedValue(page([]))
    vi.mocked(getUnreadNotificationCount).mockResolvedValue(0)
    vi.mocked(listNotificationPreferences).mockResolvedValue([
      { category: 'ATTENDANCE', channel: 'IN_APP', enabled: true, critical: true },
      { category: 'TASK', channel: 'IN_APP', enabled: true, critical: false },
    ])

    renderPage()

    expect(await screen.findByText('Notification preferences')).toBeInTheDocument()
    expect(screen.queryByText(/^email$/i)).not.toBeInTheDocument()
    expect(screen.getAllByRole('checkbox')).toHaveLength(2)
    expect(screen.getAllByText('In-app')).toHaveLength(2)
  })
})
