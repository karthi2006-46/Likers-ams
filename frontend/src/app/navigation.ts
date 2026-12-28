import {
  Bell,
  CalendarDays,
  CheckCircle2,
  CheckSquare,
  Clock3,
  ClipboardList,
  FileBarChart,
  FileSpreadsheet,
  FileText,
  LayoutDashboard,
  Settings2,
  ShieldCheck,
  UserRound,
  Users,
  type LucideIcon,
} from 'lucide-react'

export type AppRole = 'ADMIN' | 'EMPLOYEE'

export interface NavItem {
  label: string
  to: string
  icon: LucideIcon
  roles: AppRole[]
  end?: boolean
  description: string
}

export interface NavSection {
  label: string
  items: NavItem[]
}

export const NAV_SECTIONS: NavSection[] = [
  {
    label: 'Overview',
    items: [
      {
        label: 'Dashboard',
        to: '/',
        icon: LayoutDashboard,
        roles: ['ADMIN', 'EMPLOYEE'],
        end: true,
        description: 'Your daily workspace',
      },
      {
        label: 'Team attendance',
        to: '/team',
        icon: Users,
        roles: ['ADMIN'],
        description: 'Live team status',
      },
    ],
  },
  {
    label: 'People',
    items: [
      {
        label: 'Employees',
        to: '/employees',
        icon: UserRound,
        roles: ['ADMIN'],
        description: 'Accounts and profiles',
      },
      {
        label: 'Approvals',
        to: '/approvals',
        icon: ShieldCheck,
        roles: ['ADMIN'],
        description: 'Corrections and extensions',
      },
      {
        label: 'Leave',
        to: '/leave',
        icon: CalendarDays,
        roles: ['ADMIN', 'EMPLOYEE'],
        description: 'Scheduled leave',
      },
    ],
  },
  {
    label: 'My time',
    items: [
      {
        label: 'My attendance',
        to: '/attendance',
        icon: CalendarDays,
        roles: ['EMPLOYEE'],
        description: 'Daily attendance records',
      },
      {
        label: 'My hours',
        to: '/hours',
        icon: Clock3,
        roles: ['EMPLOYEE'],
        description: 'Time and break totals',
      },
      {
        label: 'My tasks',
        to: '/tasks',
        icon: CheckSquare,
        roles: ['EMPLOYEE'],
        description: 'Assigned work and timers',
      },
      {
        label: 'Completed',
        to: '/my-tasks/completed',
        icon: CheckCircle2,
        roles: ['EMPLOYEE'],
        description: 'Completed task history',
      },
      {
        label: 'Work report',
        to: '/work-report',
        icon: FileText,
        roles: ['EMPLOYEE'],
        description: 'Daily summary and blockers',
      },
    ],
  },
  {
    label: 'Planning',
    items: [
      {
        label: 'Schedules & holidays',
        to: '/schedules',
        icon: CalendarDays,
        roles: ['ADMIN'],
        description: 'Shifts, working days, holidays',
      },
      {
        label: 'Task management',
        to: '/tasks/manage',
        icon: CheckSquare,
        roles: ['ADMIN'],
        description: 'Definitions and assignments',
      },
      {
        label: 'Completed',
        to: '/tasks/completed',
        icon: CheckCircle2,
        roles: ['ADMIN'],
        description: 'Completed task history',
      },
    ],
  },
  {
    label: 'Insights',
    items: [
      {
        label: 'Reports',
        to: '/reports',
        icon: FileBarChart,
        roles: ['ADMIN', 'EMPLOYEE'],
        description: 'Recorded attendance totals',
      },
      {
        label: 'Payroll & performance',
        to: '/reports/payroll',
        icon: FileSpreadsheet,
        roles: ['ADMIN'],
        description: 'Excel and PDF exports',
      },
      {
        label: 'Work reports',
        to: '/work-reports/admin',
        icon: ClipboardList,
        roles: ['ADMIN'],
        description: 'Employee reports and edits',
      },
    ],
  },
  {
    label: 'Personal',
    items: [
      {
        label: 'Notifications',
        to: '/notifications',
        icon: Bell,
        roles: ['ADMIN', 'EMPLOYEE'],
        description: 'Your latest updates',
      },
      {
        label: 'Profile & security',
        to: '/profile',
        icon: Settings2,
        roles: ['ADMIN', 'EMPLOYEE'],
        description: 'Account and password',
      },
      {
        label: 'Business settings',
        to: '/settings',
        icon: Settings2,
        roles: ['ADMIN'],
        description: 'Policy values and history',
      },
    ],
  },
]

export function sectionsForRole(role: AppRole): NavSection[] {
  return NAV_SECTIONS.map((section) => ({
    ...section,
    items: section.items.filter((item) => item.roles.includes(role)),
  })).filter((section) => section.items.length > 0)
}

export function findNavItem(
  pathname: string,
  role: AppRole,
): { item: NavItem; section: NavSection } | null {
  for (const section of sectionsForRole(role)) {
    const item = section.items.find((entry) =>
      entry.end ? pathname === entry.to : pathname.startsWith(entry.to),
    )
    if (item) return { item, section }
  }
  return null
}
