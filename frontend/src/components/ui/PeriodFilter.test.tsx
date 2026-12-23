import { cleanup, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { PeriodFilter } from './PeriodFilter'

describe('period filter', () => {
  afterEach(cleanup)

  it('defaults to daily and reports period and date changes', async () => {
    const user = userEvent.setup()
    const onPeriodChange = vi.fn()
    const onDateChange = vi.fn()
    render(
      <PeriodFilter
        date="2026-12-05"
        onDateChange={onDateChange}
        onPeriodChange={onPeriodChange}
        period="DAILY"
      />,
    )

    expect(screen.getByRole('button', { name: 'Daily' })).toHaveAttribute('aria-pressed', 'true')

    await user.click(screen.getByRole('button', { name: 'Monthly' }))
    expect(onPeriodChange).toHaveBeenCalledWith('MONTHLY')

    await user.clear(screen.getByLabelText('Anchor date'))
    await user.type(screen.getByLabelText('Anchor date'), '2026-11-03')
    expect(onDateChange).toHaveBeenCalled()
  })
})
