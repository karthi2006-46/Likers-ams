# Project Analysis — Phase 0

**Status:** Inspection complete; implementation has not started. The SRS is a revised draft for management review, not an approved policy baseline.

## Workspace inspection

The configured workspace directory contained no files or subdirectories at inspection time. It is folder-backed and has no Git repository. Consequently, there is no existing frontend, backend, database configuration, schema, entity, repository, service, controller, DTO, security setup, API integration, test suite, or project documentation to assess or preserve. Java, Spring Boot, Maven, Node.js, and database versions cannot be determined from this workspace.

No connection to a MySQL server was configured or attempted. Existing databases and tables therefore remain unknown; this inspection did not create, alter, or access a database.

## Requirements reviewed

- `Likers_AMS_Corrected_SRS_V1.1.pdf` is a 15-page revised draft for management review. It defines a remote-work-first desktop web application, Admin and Employee roles, and the mandatory one-session-per-employee-per-scheduled-workday rule. Management policy values in its Section 17 are explicitly unresolved.
- `attendance_management_system.zip` contains a design-system Markdown file and 19 static HTML screen references: login; employee and Admin dashboards; employee tasks, hours, attendance and leave; employee and task administration; weekly planner; schedules; holidays; leave management; attendance review; reports; audit; settings; notifications; and system dialogs.
- The reference describes an indigo/slate palette (`#4F46E5`, `#F8FAFC`, `#FFFFFF`, `#0F172A`, `#64748B`, `#E2E8F0`), Inter typography, a 240px collapsible sidebar, a 64px top bar, and a desktop-first 1440×900/1280×720 layout. Its HTML is a visual reference, not a working application or reusable React component library.
- The archive’s screens load Tailwind from a CDN. At initial inspection there was no backend or database implementation; the archive itself does not establish a production frontend stack.

## Current implementation status

The original workspace had no implementation. Phase 1 has a review-only DDL proposal; Phase 2 now has a Spring Boot/React project foundation and local configuration. No business APIs, authentication, attendance, or other AMS workflows are implemented. The frontend has one foundation smoke test; there are no backend tests yet. The schema has not been installed, so Hibernate validation has not run.

## Principal gaps before implementation

The project needs an approved technical baseline and then implementation for authentication, Admin-managed accounts, schedules and holidays, single-session attendance, breaks, task assignment/timers, Admin-controlled leave, attendance evaluation and correction, audit/auth-event history, dashboards, reports, notifications, settings, and authorization. The SRS additionally requires server-side access control, concurrency-safe duplicate prevention, historical integrity, UTC timestamp storage, configurable company timezone, and idempotent scheduled processing.

Management must settle or formally defer the policy questions in `OPEN_QUESTIONS.md` before affected behavior is finalized. UI sample values and labels are illustrative and must not silently become company policy.

## Required invariants

1. At most one attendance record exists for an employee and scheduled workday; a completed workday cannot be clocked in again.
2. Login/logout never starts or stops attendance.
3. Breaks belong to that single attendance record; at most one break is active, and break time is excluded from net work.
4. At most one task timer runs for an employee; timers require active attendance, pause on break, do not auto-resume, and stop on Clock Out.
5. Task time is a subset of attendance time and is never added to attendance totals.
6. Leave is Admin-created and managed; attendance status, scheduled leave, and paid/unpaid/LOP treatment remain distinct.
7. Corrections and other required business changes preserve before/after values, actor, time, and reason; historical records remain queryable.
8. The database is manually managed in MySQL Workbench. Do not use Docker, Flyway, Liquibase, `schema.sql`, `data.sql`, or automatic schema changes. Use Hibernate `ddl-auto=validate` after the approved schema is installed.

## Phase 0 deliverables

- `PROJECT_ANALYSIS.md` — this inspection and current-state report.
- `ARCHITECTURE.md` — proposed implementation boundaries for approval.
- `DATABASE_DESIGN.md` — logical/physical model and manual-schema workflow.
- `IMPLEMENTATION_PLAN.md` — gated delivery sequence.
- `REQUIREMENT_TRACEABILITY.md` — SRS-to-module/API/test coverage map.
- `OPEN_QUESTIONS.md` — management and operational decisions still needed.
- `DECISIONS.md` — explicit constraints and decisions captured from the supplied requirements.

No live database was accessed or modified. Phase 1 DDL remains a review-only draft; Phase 2 created project scaffolding but no business workflows. The next gate is review/manual installation of the approved schema before database integration, followed by approval of the next implementation phase.
