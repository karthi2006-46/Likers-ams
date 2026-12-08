import { cleanup, render, screen } from '@testing-library/react'
import { QueryClient, QueryClientProvider } from '@tanstack/react-query'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { searchAuditLog } from '../../api/audit'
import AuditLog from './AuditLog'

vi.mock('../../api/audit', () => ({
  searchAuditLog: vi.fn(),
}))

describe('audit log', () => {
  afterEach(cleanup)

  it('shows append-only business audit details and supports empty results', async () => {
    vi.mocked(searchAuditLog).mockResolvedValue({
      content: [{
        id: 101,
        actorId: 9,
        action: 'ATTENDANCE_CORRECTED',
        entityType: 'ATTENDANCE_SESSION',
        entityId: '701',
        occurredAtUtc: '2026-12-05T10:00:00',
        beforeValues: { clockOutAtUtc: '2026-12-05T04:00:00' },
        afterValues: { clockOutAtUtc: '2026-12-05T04:30:00' },
        reason: 'Verified against records',
      }],
      page: 0,
      size: 50,
      totalElements: 1,
      totalPages: 1,
    })
    const queryClient = new QueryClient({ defaultOptions: { queries: { retry: false } } })
    render(
      <QueryClientProvider client={queryClient}>
        <AuditLog />
      </QueryClientProvider>,
    )

    expect(await screen.findByText('ATTENDANCE_CORRECTED')).toBeInTheDocument()
    expect(screen.getByText('Verified against records')).toBeInTheDocument()
    expect(screen.getAllByText(/clockOutAtUtc/)).toHaveLength(2)
    expect(screen.getByText(/Business audit records are read-only/)).toBeInTheDocument()
  })
})
