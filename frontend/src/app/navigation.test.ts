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

  it('shows Completed only for admins', () => {
    expect(paths('ADMIN')).toContain('/tasks/completed')
    expect(paths('EMPLOYEE')).not.toContain('/tasks/completed')
  })
})
