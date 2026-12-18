import { cleanup, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { afterEach, describe, expect, it, vi } from 'vitest'
import Notifications from './Notifications'
import { listNotifications, markNotificationRead } from '../../api/notifications'

vi.mock('../../api/notifications', () => ({
  listNotifications: vi.fn(),
  markNotificationRead: vi.fn(),
}))

describe('notifications', () => {
  afterEach(cleanup)

  it('marks an unread notification as read', async () => {
    const user = userEvent.setup()
    vi.mocked(listNotifications).mockResolvedValue({
      content: [{
        id: 12,
        category: 'LEAVE_SCHEDULED',
        title: 'Leave scheduled',
        message: 'Your leave is scheduled.',
        createdAtUtc: '2026-12-05T10:00:00',
        readAtUtc: null,
      }],
      page: 0,
      size: 50,
      totalElements: 1,
      totalPages: 1,
    })
    vi.mocked(markNotificationRead).mockResolvedValue({
      id: 12,
      category: 'LEAVE_SCHEDULED',
      title: 'Leave scheduled',
      message: 'Your leave is scheduled.',
      createdAtUtc: '2026-12-05T10:00:00',
      readAtUtc: '2026-12-05T11:00:00',
    })
    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    render(
      <QueryClientProvider client={queryClient}>
        <Notifications />
      </QueryClientProvider>,
    )

    await user.click(await screen.findByRole('button', { name: 'Mark as read' }))

    expect(markNotificationRead).toHaveBeenCalledWith(12, expect.anything())
  })
})
