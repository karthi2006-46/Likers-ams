# Proposed Architecture

**Status:** Architecture approved for Phase 2 foundation; Phase 3 authentication is implemented. Attendance and other business APIs remain unimplemented.

## Scope and constraints

The supplied SRS v1.1 is marked as a revised draft for management review. This proposal preserves its requirements without treating unresolved business-policy values as approved. The workspace contained no application code at Phase 0 inspection, so this is a greenfield proposal rather than a description of existing code.

Target the requested Java 21 / Spring Boot 3.x / Maven backend and React / TypeScript / Vite frontend, subject to confirmation of exact compatible versions before scaffolding. MySQL 8 is the proposed database. Do not use Docker, Flyway, Liquibase, `schema.sql`, `data.sql`, or Hibernate schema creation/update. Configure the datasource in `backend/src/main/resources/application.properties`, externalize secrets, and use `spring.jpa.hibernate.ddl-auto=validate` only after a manually approved schema is created and verified in MySQL Workbench.

## Runtime shape

```text
Desktop browser
  React + TypeScript + Vite
  React Router / Axios / TanStack Query / React Hook Form / Zod
            |
            | HTTPS, JSON REST API (/api/v1)
            v
  Spring Boot application
  Security -> Controller -> DTO/Validation -> Service/Transaction
                                      -> Repository -> JPA entities
            |
            v
  MySQL 8 (manually managed; schema validation only)
```

Email delivery and scheduled evaluation/report jobs are external integrations behind backend interfaces. Email failures must not block attendance writes. Scheduled processing must be idempotent and recoverable. Authentication uses approved server-side sessions; the exact scheduler, email provider, deployment topology, and backup mechanism require approval/design before implementation.

## Backend module boundaries

- `auth` and `security`: sign-in/out, temporary-password change, account security events, role enforcement, and password hashing.
- `employee`: Admin account/profile lifecycle; deactivation retains history.
- `schedule` and `holiday`: effective-dated schedules, working days, weekly offs, and holiday scope.
- `attendance`: workday resolution, one daily session, authoritative timestamps, net-time calculation, auto-close/evaluation, review flags, and Admin corrections.
- `breaks`: multiple sequential breaks attached to one attendance session.
- `tasks`: task/task-assignment lifecycle, comments/status, and non-overlapping timer intervals.
- `leave`: Admin-created leave, leave types/rules, team calendar, and audit/notification effects.
- `reports`, `notifications`, `audit`, and `settings`: authorized summaries/exports, in-app/email events, append-only business audit, separate authentication events, and approved configurable policies.
- `common` and `config`: API error format, validation, paging, timezone/clock configuration, and application wiring.

Controllers accept/return DTOs and delegate business rules to transactional services. Repositories own persistence queries; JPA entities are never exposed directly. Central error handling returns safe, consistent errors without internal stack traces. Authorization is enforced on every protected API, including ownership checks for employee records.

## Attendance integrity and concurrency

Resolve a workday using the configured company timezone and the employee’s effective schedule. Persist one attendance row keyed uniquely by employee and workday. A transactional Clock In operation must rely on the database unique constraint as the final concurrency guard, handle duplicate-key conflicts as a safe duplicate-state response, and never create split sessions. Choose and test the MySQL locking strategy after schema review; do not rely on frontend state or a pre-insert lookup alone.

Clock Out closes that row and is rejected if no open session exists or a break remains active, unless an explicitly approved auto-close-break policy is implemented. An automatic closure preserves the original Clock In, records system provenance and policy version, closes any open break and task timer at the same timestamp, and flags the day for review. Administrative corrections preserve original values and create an audit event rather than creating a second session.

Break and timer transitions must be coordinated transactionally with attendance state. A break pauses the active task timer; ending the break does not resume it. Clock Out stops an active timer at the server timestamp. Task intervals are reporting data only and never contribute additional attendance duration.

## Frontend boundaries

Use the supplied static HTML screens as visual guidance, not as a source of functional behavior or production data. Preserve the reference’s Inter/indigo/slate tokens, desktop navigation, tables, filters, cards, drawers, and dialogs. Replace mock values and CDN Tailwind usage with application components and local build dependencies. Every action must have a real API-backed result or be explicitly disabled with a reason; the UI is not an authorization boundary.

## Data, time, and audit

Store event timestamps in UTC and derive attendance workday from the configured company timezone. Use an injectable server clock for deterministic tests. Capture timezone/source context required by the approved privacy policy. Keep authentication events separate from business audit records. Never log passwords, hashes, tokens, database credentials, or secrets. Audit records are append-only through application APIs; database access controls/backups are operational controls, not a cryptographic hash chain.

## Proposed REST API surface

Routes are under `/api/v1`. Authentication endpoints listed below are implemented; the other representative routes remain proposed.

| Area | Representative routes | Access |
|---|---|---|
| Authentication | `POST /auth/login`, `POST /auth/logout`, `POST /auth/password/change` | Public login; authenticated session for logout/password change. |
| Employees | `GET/POST /employees`, `GET/PUT /employees/{id}`, `POST /employees/{id}/deactivate`, `POST /employees/{id}/reactivate` | Admin; employees may read only their own permitted profile. |
| Dashboard | `GET /dashboard/me`, `GET /dashboard/admin` | Employee own summary; Admin team summary. |
| Attendance | `GET /attendance/me/today`, `GET /attendance/me`, `POST /attendance/clock-in`, `POST /attendance/clock-out` | Employee own data; Admin filtered team records. |
| Breaks | `POST /attendance/breaks/start`, `POST /attendance/breaks/{id}/end` | Employee's active attendance only. |
| Corrections/review | `GET /attendance/review`, `POST /attendance/{id}/corrections`, `POST /attendance/explanations`, `POST /attendance/explanations/{id}/decision` | Admin review/correction; employee may submit/view own explanation only. |
| Tasks/timers | `GET /tasks/me`, `POST /tasks`, `PUT /tasks/{id}`, `POST /tasks/{id}/assignments`, `PATCH /task-assignments/{id}`, `POST /task-timers/start`, `POST /task-timers/{id}/stop` | Admin manages tasks/assignments; employee updates own assignment and timer only. |
| Schedules/holidays | `/schedules`, `/schedule-assignments`, `/holidays` | Admin write; read permissions follow approved policy. |
| Leave | `GET /leaves/me`, `GET/POST /leaves`, `PUT /leaves/{id}`, `POST /leaves/{id}/cancel` | Admin manages records; employee reads own scheduled leave. |
| Reports | `GET /reports/attendance`, `GET /reports/tasks`, `GET /reports/leaves`, authorized export routes | Admin all permitted data; employee own permitted summaries only. |
| Notifications | `GET /notifications`, `GET /notifications/unread-count`, `POST /notifications/{id}/read`, `POST /notifications/read-all` | Authenticated user, own notifications only. |
| Audit/settings | `GET /audit`, `GET/PUT /settings`, `GET/PUT /report-recipients` | Admin only; audit is read-only. |

Use DTOs, Jakarta validation, bounded pagination/filtering, and consistent safe errors with correlation IDs. Mutating requests use server timestamps and transactional services; idempotency keys should be accepted where retry safety requires them. Final route names for unimplemented modules and shared response conventions remain implementation decisions.

## Approval gates / decisions not made here

This proposal does not choose numeric attendance thresholds, leave entitlements, break enforcement, report recipients, email provider, deployment/security topology, or payroll export scope. See `OPEN_QUESTIONS.md`. Do not create physical SQL or bootstrap an application until the user approves the baseline and the relevant management decisions are resolved or formally deferred.
