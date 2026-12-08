# Implementation Plan

**Status:** Phases 0–9 are implemented or drafted as documented below. Phase 9 adds employee/Admin dashboards and attendance history. Phases 10–17 remain in progress; database validation is still blocked on operator-managed MySQL setup.

## Phase 0 — Inspection and baseline

At original inspection the workspace had no application code; SRS v1.1 is a revised management-review draft and the UI ZIP is a set of static design references. Phase 0 analysis/traceability documents and Phase 1 review-only DDL were prepared. Phase 2 added frontend/backend project configuration and a foundation screen; no live database was accessed or modified.

## Phase 1 — Approve architecture and manual database design

The user approved proceeding with Phase 1 design. The architecture and proposed logical/physical schema are now documented; draft scripts are in `database/create_tables.sql` and `database/indexes.sql`. Resolve or formally defer the applicable management decisions, confirm MySQL version, review schema/index/transaction assumptions, and agree exact Java/Spring/Maven and frontend dependency versions.

**Status:** Design draft prepared, not schema-approved or executed. **Gate:** user approves/revises the physical schema and policy boundaries; developer manually installs the approved schema in Workbench; Hibernate validation passes later when entities exist. No database connection or DDL execution has occurred.

## Phase 2 — Configuration and project foundation

Create the approved frontend/backend structure and local run configuration. Use environment-based secrets and MySQL `ddl-auto=validate`. Add health/error conventions and focused test/build commands. No automatic DDL or schema seeding.

**Status:** Project/configuration foundation prepared and its frontend smoke test, lint, production build, and Maven compilation passed at Phase 2 completion. Subsequent Phase 3 work added authentication tests and screens; the Phase 3 verification status is recorded below. MySQL Workbench installation and Hibernate schema validation remain blocked until the schema is reviewed and manually installed.

**Gate:** clean frontend build, backend tests, and validated connection to the developer-approved schema.

## Phase 3 — Authentication and authorization

Implemented server-side sessions, BCrypt authentication, login lockout, required first-login password changes, explicit logout, Admin/Employee role authorities, temporary-password route restrictions, idle and absolute session expiry, separate authentication event persistence, and an opt-in one-time Admin bootstrap command.

**Status:** Backend unit/HTTP security tests and frontend sign-in/password-change tests pass; frontend lint and production build pass. Database startup/schema validation, live MySQL persistence, real browser interaction, production HTTPS cookie settings, and deployment-specific expiry behavior remain unverified. No SQL was changed or executed.

**Gate:** automated Phase 3 checks pass. Do not claim database validation until the developer manually installs the approved schema and Hibernate `validate` succeeds.

## Phase 4 — Employee management

Admin-only employee account/profile list, search, paginated detail, create, edit, activate/deactivate, duplicate-identifier validation, bcrypt password handling, audit history, and session invalidation on committed deactivation. Initial passwords are supplied by the Admin and employees must change them at first sign-in. Schedule assignment remains in Phase 5.

**Status:** Implemented; all 45 backend tests, all 13 frontend tests, frontend lint, and production build pass. No SQL or database was changed or accessed.

**Gate:** Automated verification is complete; user review is required before Phase 5. MySQL schema validation remains unverified until the developer manually installs the approved schema.

## Phase 5 — Schedules and holidays

Implemented fixed, flexible daily, and flexible weekly schedules; ISO working days; optional, unset-by-default grace periods; employee-specific effective-dated assignments; holiday CRUD/status management; global or employee-scoped holidays; and audit records. Assignment ranges are inclusive and overlap is rejected under an employee-row lock. Assigned schedule definitions cannot be edited; create a new definition to preserve prior meaning.

**Status:** Implemented and reviewed. Assignment closure is one-time, audited, and cannot be backdated before the configured company-local date. It is unavailable while the timezone is unset or invalid. Group-targeted assignments/scopes are not implemented. MySQL mapping validation and live persistence are unverified; the Phase 5 grace-period column remains only in the manual schema draft.

**Gate:** Automated verification passed; the user approved continuation. MySQL schema approval/installation and Hibernate validation remain pending. The timezone must be supplied by management before using date-dependent schedule/attendance operations. Company working days/hours and grace period remain configurable or unset; no company policy is invented.

## Phase 6 — Single-session attendance engine

Implemented employee-only `today`, Clock In, and Clock Out APIs. Workday attribution uses an explicitly configured company timezone; events are server-timestamped in UTC. Clock In requires an active employee, an assigned active schedule, and a scheduled weekday; an employee-row pessimistic lock serializes attendance changes, while the existing unique `(employee_id, workday)` database constraint is the final duplicate guard. Same-day completed sessions cannot restart; open previous-day sessions block a new Clock In; repeated Clock Out has no repeated audit effect. All business events are audited.

**Status:** Phase 6 verification passed all 83 backend tests before Phase 7. Service and HTTP authorization/CSRF tests cover timezone-to-workday conversion, schedule validation, duplicate/reclock prevention, repeated Clock Out, status, auditing, and explicit timezone configuration. Actual concurrent requests, MySQL constraint behavior, Hibernate mapping validation, holidays/leave evaluation, auto-close, reminders, and dashboard integration remain unverified or deferred. No SQL or database was changed or accessed.

**Gate:** Phase 6 was approved before Phase 7. Do not claim concurrent database behavior or persistence validation until tested against the manually approved MySQL schema.

## Phase 7 — Break management

Implemented employee-only break start/end APIs inside the existing attendance session. Employee-row locking serializes break changes with Clock Out; the existing unique active-break key remains the database guard. Only one break may be active, intervals must be chronological and contained within the active session, and Clock Out is rejected until the active break is explicitly ended. Attendance responses expose break intervals and totals, report `ON_BREAK`, and subtract break duration from net work. Break transitions are audited. Phase 8 now pauses the active task timer in the same transaction at break start; break end does not resume it.

**Status:** `mvn clean test` passes all 97 backend tests. Service and HTTP tests cover sequential breaks, active-break guards, chronological boundaries, net-time calculation, audit events, employee-only access, CSRF, and Clock Out blocking. Hibernate mapping validation and MySQL concurrency behavior remain unverified. The existing manual schema already includes the `attendance_break` table; no SQL was changed or executed.

**Gate:** Phase 7 was approved; Phase 8 proceeded with the user's approval.

## Phase 8 — Task management and timers

Implemented Admin task create/edit/archive and assignment planning, employee-owned assignment status/comments/history, one active task timer, timer interval history, pause-on-break, no automatic resume, and stop-on-Clock-Out. Task definitions and assignments are audited; assignment titles are snapshotted for historical reporting. Timer transitions share the attendance transaction and server timestamp for break start and Clock Out. Recurrence is stored as metadata without generating repeated assignments. Task completion is stored as `DONE` to match the existing SQL draft; its additional `BLOCKED` status is also retained.

**Status:** Phase 8 verification passed all 125 backend tests before Phase 9 changes. Existing Mockito/ByteBuddy self-attachment and unchecked-test warnings remain. No SQL was changed or executed and MySQL/Hibernate validation, persistence, and actual concurrent requests remain unverified.

**Gate:** Phase 8 is implemented; the latest full backend verification also includes the subsequent Phase 9 changes.

## Phase 9 — Employee/Admin dashboards and attendance history

Added employee Dashboard, My Tasks, My Hours, and My Attendance views; explicit Clock In/Out and break actions; task status and timer controls; and Admin dashboard/team-attendance and review-summary views. Added employee-scoped paginated attendance history and Admin-only paginated team state/review summary APIs. User identity and team access are protected by backend role checks. Dashboard work uses the documented Likers palette and one daily session.

**Status:** Backend history/team-state services and HTTP role checks passed 40 targeted tests. Frontend dashboard flows passed 11 targeted tests; `npm run lint` and `npm run build` passed. The build reports a >500 kB main JavaScript chunk, which should be addressed during Phase 16 integration. MySQL remains unverified.

**Gate:** Phase 9 implementation is present; full frontend suite and complete role/API workflows remain part of Phase 17 verification.

## Phase 10 — Admin-controlled leave

Implement leave types and Admin scheduling/edit/cancellation; overlap validation, team calendar, employee read-only view, and notifications. Do not implement self-service requests from the older master-prompt list; SRS v1.1 explicitly excludes them.

**Gate:** leave authorization, overlap, edits/cancellations, audit, and notification tests pass.

## Phase 11 — Attendance review, explanations, and corrections

Implement auto-close/review handling, employee explanations without direct attendance mutation, Admin decisions, correction validation, preserved before/after values, and recalculation.

**Gate:** AT-09 and AT-15 through AT-17 coverage pass; no second attendance record is created.

**Status:** Employee explanations and Admin flag/decision/correction workflows are implemented with audit and notification records. Corrections preserve before/after values and recalculate the same session. Auto-close and corrections to auto-closed sessions remain blocked pending approved policy. Phase 11 core tests pass; the full gate remains incomplete until AT-09 is resolved.

## Phase 12 — Absence and LOP evaluation

Implement end-of-day evaluation only after approved policies, with holiday/weekly-off/leave precedence, policy-version traceability, and separate status/pay treatment.

**Gate:** deterministic, idempotent job tests against approved thresholds and cut-off values.

**Status:** Attendance result, explanation, correction, and policy-version fields are mapped to the existing draft schema. Evaluation is not implemented because no cut-off, threshold, precedence, or pay-treatment policy has been approved.

## Phase 13 — Reports and exports

Implement permission-scoped daily/weekly/monthly summaries and the approved export formats. Payroll-ready export remains excluded unless management explicitly approves it for release 1.

**Gate:** totals reconcile to source sessions/breaks, task time is not double counted, access controls and export tests pass.

**Status:** JSON attendance summaries are implemented for daily, ISO-weekly, and monthly periods with Admin team/employee filtering and Employee own-data scope. Totals use recorded sessions and breaks only; task time is excluded. Export formats, report recipients, and delivery are unresolved and remain unimplemented.

## Phase 14 — Notifications and email delivery

Implement in-app unread/read state and configured email for approved events; record safe delivery metadata and retry idempotently.

**Gate:** provider failure does not block attendance and retries do not duplicate user-visible events.

## Phase 15 — Audit log and settings

Complete append-only business audit search and approved settings/policy version management.

**Gate:** backend authorization, sensitive-data exclusion, and old/new/reason audit tests pass.

## Phase 16 — Full frontend/backend integration

Complete the remaining reference screens, role-aware navigation, accessible system dialogs, loading/error/empty states, and API-backed actions.

**Gate:** integrated workflows pass in supported desktop browsers; no functional placeholder actions remain.

## Phase 17 — Quality and release readiness

Run targeted and full tests, build/package, security review, database validation, backup/restore procedure review, and acceptance scenarios AT-01 through AT-20. Document operational configuration and unresolved limitations.

**Gate:** report actual results; do not claim completion where tests, policies, database setup, or security evidence are missing.

## Explicit deferrals

No Docker, Docker Compose, Flyway, Liquibase, automatic schema migrations, payroll calculation/provider integration, employee self-service leave requests, or unapproved numeric attendance/leave policies. Production HTTPS, 2FA, retention, backup/recovery targets, and deployment design require operational decisions.
