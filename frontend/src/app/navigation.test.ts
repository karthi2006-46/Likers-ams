import { describe, expect, it } from 'vitest'
import { sectionsForRole } from './navigation'

function paths(role: 'ADMIN' | 'EMPLOYEE'): string[] {
  return sectionsForRole(role).flatMap((section) => section.items.map((item) => item.to))
}

describe('navigation after the removal request', () => {
  it('removes the review queue for admins and employees', () => {
    expect(paths('ADMIN')).not.toContain('/reviews')
    expect(paths('EMPLOYEE')).not.toContain('/reviews')
  })

  it('removes the audit log page for admins but keeps approvals', () => {
    expect(paths('ADMIN')).not.toContain('/audit')
    expect(paths('ADMIN')).toContain('/approvals')
  })

  it('keeps the admin Completed path admin-only and gives employees their own Completed page', () => {
    expect(paths('ADMIN')).toContain('/tasks/completed')
    expect(paths('EMPLOYEE')).not.toContain('/tasks/completed')
    expect(paths('EMPLOYEE')).toContain('/my-tasks/completed')
    expect(paths('ADMIN')).not.toContain('/my-tasks/completed')
  })

  it('exposes the employee Work report sidebar item only to employees', () => {
    expect(paths('EMPLOYEE')).toContain('/work-report')
    expect(paths('ADMIN')).not.toContain('/work-report')
  })

  it('exposes Work Report Inbox for admins and no legacy work reports or review queue items', () => {
    const adminItems = sectionsForRole('ADMIN').flatMap((section) => section.items)
    expect(adminItems.map((item) => item.to)).toContain('/work-report-inbox')
    expect(adminItems.find((item) => item.to === '/work-report-inbox')?.label)
      .toBe('Work Report Inbox')
    expect(paths('ADMIN')).not.toContain('/work-reports/admin')
    expect(paths('ADMIN')).not.toContain('/reviews')
    expect(paths('EMPLOYEE')).not.toContain('/work-report-inbox')
  })
})
