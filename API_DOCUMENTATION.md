# Authentication API

Phase 3 exposes the following session-authentication endpoints under `/api/v1/auth`. All requests and responses use JSON except where noted. Authentication state is held in an HttpOnly server-session cookie; clients must not store session identifiers.

## CSRF token

`GET /api/v1/auth/csrf` is public and returns a token bound to the server session:

```json
{"token":"<csrf-token>"}
```

Send that token in the `X-CSRF-TOKEN` header for every state-changing request, including login, password change, and logout. Fetch a fresh token after login because successful authentication rotates the session and clears the previous CSRF token.

## Sign in

`POST /api/v1/auth/login`

```json
{"loginId":"employee-1","password":"<password>"}
```

Success (`200`) returns the current account and whether a first-login password change is required:

```json
{"loginId":"employee-1","role":"EMPLOYEE","mustChangePassword":false}
```

Invalid credentials return `401` with a generic message. A successful login records authentication only; it never clocks in or creates attendance.

## Current account

`GET /api/v1/auth/me` requires an authenticated session and returns the same account response as sign-in.

## Change password

`POST /api/v1/auth/password/change` requires an authenticated session and a valid CSRF token:

```json
{
  "currentPassword":"<current-password>",
  "newPassword":"<new-password>"
}
```

The new password must meet the configured minimum length. Success returns `204`, changes the BCrypt hash, clears the temporary-password flag, records a `PASSWORD_CHANGED` authentication event, and invalidates the user's active sessions. Sign in again with the new password. Policy violations return `400`; incorrect current credentials return `401`.

Accounts marked as requiring a temporary-password change can access only the authentication endpoints needed to inspect the session, change the password, or sign out; backend authorization enforces this restriction.

## Sign out

`POST /api/v1/auth/logout` requires an authenticated session and a valid CSRF token. Success returns `204`, invalidates the server session, and records a separate `LOGOUT` authentication event. It does not clock out or alter attendance.

## Security policy

Session idle timeout is configured by `AMS_SESSION_IDLE_TIMEOUT` (default `30m`); absolute timeout by `AMS_SESSION_ABSOLUTE_TIMEOUT` (default `8h`). Failed-login threshold/duration are `AMS_AUTH_MAX_FAILED_ATTEMPTS` (default `5`) and `AMS_AUTH_LOCKOUT_DURATION` (default `15m`). Passwords must meet `AMS_PASSWORD_MIN_LENGTH` (default `12`) and not exceed BCrypt's 72 UTF-8 byte limit. These values do not create or alter database schema.

The one-time Admin bootstrap is documented in [README.md](README.md). MFA is not enabled for release 1, and email password recovery is deferred. Database-backed authentication cannot be exercised until the developer manually installs the approved schema and Hibernate validation succeeds.

## Employee management API

The Admin-only endpoints below manage Employee accounts. All writes require the authenticated server session and `X-CSRF-TOKEN`; Employee-role accounts receive `403`. Responses contain profile/account status only and never include passwords or password hashes. There is no employee deletion endpoint; deactivate accounts to preserve historical references.

### List and inspect

`GET /api/v1/employees` accepts `page` (zero-based), `size` (default `20`, maximum `100`), `search` (up to 254 characters), `active` (`true`/`false`), and `sort` (default `employeeCode,asc`; fields are allow-listed). The response contains `content`, `page`, `size`, `totalElements`, and `totalPages`. Search covers login ID, employee code, email, name, department, and designation.

`GET /api/v1/employees/{employeeId}` returns one Employee profile. Admin accounts are not exposed through these Employee endpoints.

### Create

`POST /api/v1/employees` creates an `EMPLOYEE` account; role is not caller-selectable. Admin supplies the initial temporary password. It must meet the configured minimum and stay within BCrypt's 72 UTF-8 byte limit. The password is BCrypt-hashed, `mustChangePassword` is set, and only the employee can remove that restriction by changing the password at first sign-in.

```json
{
  "loginId": "employee-1",
  "employeeCode": "EMP-1",
  "email": "employee@example.test",
  "firstName": "Test",
  "lastName": "Employee",
  "department": "Engineering",
  "designation": "Developer",
  "initialPassword": "<temporary-password>"
}
```

Success returns `201 Created` with the profile response and `Location` header. The password is never returned or included in the business audit record.

### Edit and status

`PUT /api/v1/employees/{employeeId}` updates login ID, employee code, email, name, department, and designation. It does not change role, password, active status, or historical records.

`PATCH /api/v1/employees/{employeeId}/active` takes `{"active":false}` or `{"active":true}`. Deactivation preserves history and expires registered employee sessions after the change commits.

Create/update/status changes write append-only application audit entries with actor, timestamp, entity, and before/after profile values. Duplicate login IDs, employee codes, or email addresses return `409`; invalid request fields return `400`; unknown/non-Employee IDs return `404`.

## Schedule management API

Schedule management is Admin-only under `/api/v1/schedules`. All writes require the authenticated server session and `X-CSRF-TOKEN`.

### List and define schedules

`GET /api/v1/schedules` accepts zero-based `page`, `size` (default `20`, maximum `100`), optional `active`, and allow-listed `sort` fields (`name`, `scheduleType`, `active`, `createdAtUtc`). The response contains `content`, `page`, `size`, `totalElements`, and `totalPages`.

`POST /api/v1/schedules` and `PUT /api/v1/schedules/{scheduleId}` accept:

```json
{
  "name": "Engineering weekdays",
  "scheduleType": "FIXED",
  "fixedStartTime": "09:00:00",
  "fixedEndTime": "17:00:00",
  "requiredMinutes": null,
  "allowedStartTime": null,
  "allowedEndTime": null,
  "gracePeriodMinutes": null,
  "workingDays": [1, 2, 3, 4, 5]
}
```

`scheduleType` is `FIXED`, `FLEXIBLE_DAILY`, or `FLEXIBLE_WEEKLY`. Fixed shifts require start/end times with end later than start; overnight shifts are not supported. Flexible schedules require positive `requiredMinutes` and may use a paired allowed-time window. `workingDays` uses ISO numbering (Monday `1` through Sunday `7`) and must contain at least one day. The optional grace period is nullable; null means not configured, not zero. No company defaults or attendance thresholds are assumed.

A schedule with assignment history cannot be edited; create a new definition to preserve the old schedule's meaning. `PATCH /api/v1/schedules/{scheduleId}/active` takes `{"active":false}` or `{"active":true}`. Deactivation is reversible and retains history.

### Assign schedules to employees

`GET /api/v1/schedules/{scheduleId}/assignments` returns that schedule's assignments. `POST /api/v1/schedules/{scheduleId}/assignments` accepts one active Employee account and an inclusive effective date range:

```json
{"employeeId":42,"effectiveFrom":"2027-01-01","effectiveTo":null}
```

`effectiveTo` may be null for an open-ended assignment. Overlapping ranges for one employee return `409`; writes lock the employee row before checking overlap so concurrent assignments are serialized. To replace an open-ended assignment, first close it with `PATCH /api/v1/schedules/assignments/{assignmentId}/end-date` and body `{"effectiveTo":"2027-06-30"}`, then create the non-overlapping replacement. A closed assignment cannot be changed again. Assignment changes are audited. Employee-group assignment is not available in this increment.

The close date cannot be earlier than the current date in the configured company timezone; an unset or invalid `AMS_COMPANY_TIME_ZONE` returns `503`. The date is inclusive, so closing through today keeps the assignment effective for the current workday.

### Holiday calendar

Holiday management is Admin-only under `/api/v1/holidays`; writes require CSRF. `GET /api/v1/holidays` accepts `page`, `size` (maximum `100`), optional `active`, `fromDate`, `toDate`, and allow-listed sorting. The date range is inclusive.

`POST /api/v1/holidays` creates a holiday; `PUT /api/v1/holidays/{holidayId}` edits it. A global holiday uses `appliesGlobally: true` and an empty `employeeIds` list. An employee-scoped holiday uses `appliesGlobally: false` and one or more Employee IDs:

```json
{
  "holidayDate": "2027-01-01",
  "name": "New Year",
  "holidayType": "Company",
  "appliesGlobally": true,
  "employeeIds": []
}
```

Holiday type is a required text value; the company holiday taxonomy remains configurable rather than hardcoded. `PATCH /api/v1/holidays/{holidayId}/active` activates/deactivates a record without deleting it. Holiday edits/status changes and schedule changes write business audit records. Group-scoped holidays are not available in this increment.

Invalid schedule/holiday values return `400`; unknown resources return `404`; duplicate schedule names, overlapping assignments, and applicable persistence conflicts return `409`. No schedule/holiday API has a delete operation. MySQL persistence and Hibernate schema validation remain unverified until the developer manually installs and approves the schema. The nullable grace-period field is in `database/create_tables.sql`; for an earlier manually installed draft, inspect and, if absent, apply `database/phase5_schedule_grace_period.sql` manually in Workbench.

## Employee attendance API

Attendance actions are employee-only and operate on the authenticated employee's own account. Login and logout do not call these endpoints and never change attendance. All timestamps are server-generated UTC; the workday is derived using the explicitly configured `AMS_COMPANY_TIME_ZONE`. If that setting is empty or invalid, workday resolution and Clock In return `503` rather than assuming a timezone. An already-active session can still be displayed and clocked out using its persisted workday/timezone.

`GET /api/v1/attendance/today` returns the authenticated employee's active session, if any, otherwise the session for the current company-local workday, or a `NOT_STARTED` state:

```json
{
  "id": 701,
  "employeeId": 42,
  "workday": "2026-12-05",
  "clockInAtUtc": "2026-12-04T20:00:00",
  "clockOutAtUtc": null,
  "timezoneId": "Asia/Kolkata",
  "state": "WORKING",
  "workedSeconds": 3600,
  "breakSeconds": 0,
  "breaks": []
}
```

`POST /api/v1/attendance/clock-in` creates the employee's single session for the current scheduled workday. It requires an active employee, an active schedule assignment, and a working weekday in that schedule. A database unique constraint on employee/workday and a transaction that locks the employee row prevent duplicate sessions. A second Clock In, an open session from another workday, an unscheduled day, or a completed same-day session returns `409`.

`POST /api/v1/attendance/clock-out` closes the active session using the server timestamp. Repeating Clock Out after completion returns the same completed session without another audit event when the company timezone is configured; Clock Out with no current/active session returns `409`. Clock Out can close an active session carried over from a previous workday, even if timezone configuration is later removed. Clock Out is rejected with `409` while a break is active.

`POST /api/v1/attendance/breaks/start` starts a break inside the employee's active session. `POST /api/v1/attendance/breaks/{breakId}/end` ends that active break in the same session. Multiple sequential breaks are supported, but a second active break, a break outside an active session, or an end request for another session's break returns `409`. Start/end times come from the server and are stored as UTC. Starting a break does not create another attendance session.

Response states are `NOT_STARTED`, `WORKING`, `ON_BREAK`, and `COMPLETED`. `breaks` contains the ordered intervals with their IDs and UTC start/end times; durations are calculated only through the session Clock Out or current response timestamp. `breakSeconds` is the accumulated break time, and `workedSeconds` is elapsed attendance time minus breaks (including elapsed time in an active break). Clock Out is permitted only after the active break is explicitly ended. Break start/end and attendance clock events are written to the business audit log.

All attendance POST requests require `X-CSRF-TOKEN`. Admin accounts receive `403` for employee attendance actions. The existing manual schema draft already defines `attendance_break` and its active-employee uniqueness constraint; no SQL script was changed or executed for this increment. Database-backed execution, Hibernate validation, and concurrent-request behavior have not been validated against MySQL; the developer must manually install/approve the schema and run Hibernate `validate`.

### Attendance history

`GET /api/v1/attendance/history` returns only the authenticated Employee's attendance records, newest workday first. Optional `from` and `to` use inclusive ISO dates (`YYYY-MM-DD`). If omitted, the API defaults to the most recent 30 calendar days ending on the current company-local date; requests are limited to a maximum 366-day date window. `page` is zero-based, `size` defaults to 20 and is capped at 100, and `sort` accepts only `workday`.

The response contains `content`, `page`, `size`, `totalElements`, and `totalPages`; each content item uses the attendance response shape above, including the one session's breaks, net work seconds, break seconds, and state. Invalid or reversed ranges return `400`. Admins receive `403`; there is no employee ID query parameter, so callers cannot select another employee's history.

### Admin team state and review summary

- `GET /api/v1/admin/attendance/team-state` is Admin-only. It returns a paginated active Employee roster with current attendance state, using the active session if one exists (including an open earlier-workday session), otherwise the session for the current company-local workday, or `NOT_STARTED`. Default page size is 20, maximum 100; supported sort fields are `employeeCode`, `firstName`, `lastName`, and `department`.
- `GET /api/v1/admin/attendance/review-summary` is Admin-only and returns `{"needsReviewCount":0}` for records currently flagged for review. The count does not auto-close sessions or classify attendance.

Team-state workday resolution requires the configured company timezone; an unset/invalid value returns `503`. Review-summary counting does not require the timezone. These read APIs do not expose employee attendance mutations to Admins; corrections are a later phase.

## Task management and timers API

Task endpoints are under `/api/v1`. State-changing requests require the authenticated server session and `X-CSRF-TOKEN`; all task and timer endpoints enforce their role in the backend.

### Admin task management

- `GET /api/v1/tasks` lists tasks. `archived` defaults to `false`; `page` is zero-based, `size` defaults to `20` and is capped at `100`. Sort fields are allow-listed.
- `POST /api/v1/tasks` creates a task. `PUT /api/v1/tasks/{taskId}` edits an active task.
- `PATCH /api/v1/tasks/{taskId}/archive` archives a task without deleting its assignment or timer history. A task with a running timer cannot be archived.
- `GET /api/v1/tasks/{taskId}/assignments` lists assignments; `POST /api/v1/tasks/{taskId}/assignments` assigns an active Employee to an explicit scheduled date.

Task definitions accept `title`, optional `description` and `projectName`, `priority` (`LOW`, `MEDIUM`, `HIGH`, `URGENT`), `recurrence` (`NONE`, `DAILY`, `WEEKLY`), and optional `startsOn`/`dueOn` dates. The assignment date must be within the task's configured date range. Description text is limited by the existing MySQL `TEXT` column's 65,535 UTF-8-byte capacity. Recurrence is stored as task metadata; it does not generate repeated assignments. Create explicit assignments for each scheduled date.

### Employee assignments and history

- `GET /api/v1/employee/tasks/assignments` lists only the authenticated employee's assignments.
- `PATCH /api/v1/employee/tasks/assignments/{assignmentId}/status` changes an owned assignment to `TODO`, `IN_PROGRESS`, `ON_HOLD`, `DONE`, `CANCELLED`, or `BLOCKED`.
- `POST` and `GET /api/v1/employee/tasks/assignments/{assignmentId}/comments` add/list comments for that employee's assignment.
- `GET /api/v1/employee/tasks/assignments/{assignmentId}/timers` returns only that employee's timer intervals for the assignment.
- Admins can inspect assignment comment and timer history with `GET /api/v1/tasks/assignments/{assignmentId}/comments` and `/timers`.

Assignment access is checked in the service as well as by route authorization; an Employee cannot read or change another Employee's assignment. Assignment title snapshots and timer intervals remain available after task archival.

### Task timers

- `GET /api/v1/task-timers/active` returns the running timer or `204 No Content`.
- `POST /api/v1/task-timers` starts a timer with `{"taskAssignmentId":901}`.
- `POST /api/v1/task-timers/{timerId}/stop` stops the authenticated employee's active timer.

A timer can start only for an assignment scheduled on the active attendance workday, while the employee is clocked in, not on break, and with no other timer running. The employee row is locked before timer changes, serializing timer start/stop with attendance break and Clock Out transitions; the existing unique active-timer key is the database backstop. Starting a `TODO` assignment changes it to `IN_PROGRESS`. A break ends the current interval with reason `BREAK`; ending the break does not restart it. The employee explicitly starts a new interval to resume. Clock Out ends any active interval with reason `CLOCK_OUT` at the same server timestamp used by attendance. Manual stop uses `MANUAL`. Each interval is tied to its assignment and the one attendance session.

Timer duration is derived from server-recorded UTC interval timestamps. It remains separate from attendance totals and must not be added to net attendance time. The existing SQL enum stores the completed assignment state as `DONE` (the corresponding business wording may be “completed”); the SQL draft also allows `BLOCKED`. These schema values are preserved rather than changing the manually managed schema. No SQL was changed or executed. MySQL mapping validation, persistence, and concurrent-request behavior remain unverified until the developer manually installs/approves the schema and runs Hibernate `validate`.

## Admin-controlled leave and in-app notifications

Leave type and schedule writes require the authenticated Admin session and CSRF token. There is no employee leave-request endpoint.

- `GET /api/v1/admin/leave-types` lists all leave types, including inactive types.
- `POST /api/v1/admin/leave-types` creates a type with `name` and `payTreatment` (`PAID` or `UNPAID`).
- `PUT /api/v1/admin/leave-types/{leaveTypeId}` updates its name/treatment; `PATCH /api/v1/admin/leave-types/{leaveTypeId}/active` takes `{"active":false}` or `{"active":true}`.
- `GET /api/v1/admin/leaves` returns a paginated team calendar/history and accepts optional `employeeId`, inclusive overlap filters `from`/`to`, and allow-listed sorting.
- `POST /api/v1/admin/leaves` schedules a leave:

```json
{
  "employeeId": 42,
  "leaveTypeId": 13,
  "startsOn": "2027-01-04",
  "endsOn": "2027-01-05",
  "reason": "Admin note"
}
```

- `PUT /api/v1/admin/leaves/{leaveId}` changes leave type, dates, and reason; employee ownership is immutable.
- `POST /api/v1/admin/leaves/{leaveId}/cancel` accepts `{"reason":"Coverage changed"}`. Cancellation is retained as a status and cancellation reason, not a delete.
- `GET /api/v1/leaves` is Employee-only and returns only the authenticated employee's leave records. The employee cannot create, edit, or cancel leave.

Scheduled leave uses inclusive dates. Reversed ranges return `400`; overlapping `SCHEDULED` leave for the same employee returns `409`. Schedule and edit operations lock the employee row before checking overlap so concurrent leave writes for one employee are serialized. Leave type selection for new records requires an active type. No allowance limits, eligibility rules, absence consumption, accrual, or payroll calculation is implemented. Changes and cancellations produce append-only business audit records and an in-app notification for the affected employee.

`GET /api/v1/notifications` returns the authenticated user's newest notifications; `PATCH /api/v1/notifications/{notificationId}/read` marks only that user's notification read. Repeated delivery with the same per-user idempotency key is ignored. The in-app UI displays read/unread state. Email is not sent; no provider/configuration has been approved. The checked-in schema draft already defines the `leave_type`, `scheduled_leave`, and `notification` tables. No SQL was modified or executed; Hibernate validation and database-backed locking remain unverified pending operator setup.

## Attendance review and corrections

Employee routes are bound to the authenticated employee; Admin routes require the Admin role and CSRF protection for writes.

- `GET /api/v1/attendance/reviews` returns only the authenticated employee's flagged sessions.
- `POST /api/v1/attendance/{sessionId}/explanation` accepts `{"reason":"...","supportingNote":"..."}`. It creates a pending explanation and marks the associated day result `NEEDS_REVIEW`; it does not change the attendance session or assign pay treatment.
- `GET /api/v1/admin/attendance/reviews` returns a paginated Admin review queue. `GET /api/v1/admin/attendance/review-summary` returns the current review count.
- `POST /api/v1/admin/attendance/sessions/{sessionId}/review` accepts `{"reason":"..."}` to flag a completed session.
- `POST /api/v1/admin/attendance/explanations/{explanationId}/decision` accepts `{"decision":"ACCEPTED","reason":"..."}` or `{"decision":"REJECTED","reason":"..."}`. The decision, reviewer, timestamp, reason, session review closure, and notification are recorded; the action does not infer a final attendance or pay classification.
- `PUT /api/v1/admin/attendance/sessions/{sessionId}/correction` accepts `{"clockInAtUtc":"2026-12-05T08:00:00","clockOutAtUtc":"2026-12-05T16:30:00","reason":"..."}` and returns the recalculated attendance response. It is limited to completed, non-auto-closed sessions; Clock Out must follow Clock In and corrected bounds must contain every completed break. Before/after snapshots and the reason are stored in the correction and audit records. A correction updates the existing session and does not create another attendance session.

Auto-close and timestamp correction for auto-closed sessions remain disabled pending approval of the applicable policy. Review decisions intentionally do not set PRESENT/LOP/pay treatment. The checked-in schema draft contains the `attendance_day_result`, `attendance_explanation`, and `attendance_correction` tables; mappings have not been validated against MySQL. No SQL was modified or executed.

## Attendance reports

- `GET /api/v1/admin/reports/attendance?period=DAILY|WEEKLY|MONTHLY&date=YYYY-MM-DD&employeeId={optional}` is Admin-only and can summarize all employees or one employee.
- `GET /api/v1/reports/attendance?period=DAILY|WEEKLY|MONTHLY&date=YYYY-MM-DD` is Employee-only and always scopes to the authenticated employee.

Daily uses the supplied date, weekly uses the ISO Monday–Sunday week containing it, and monthly uses that calendar month. Responses aggregate recorded attendance sessions and break durations by employee. Net work is derived from session duration minus breaks; task timer values are not included. Missing sessions, absence, leave precedence, and pay treatment are not inferred. These are JSON APIs only: export formats, report recipients, and automated delivery remain pending approval.

## Business audit search

`GET /api/v1/admin/audit` is Admin-only and read-only. Optional filters are `from` and `to` (inclusive UTC calendar dates), `actorId`, exact `action`, and `entityType`; `page` defaults to 0 and `size` defaults to 50 and is capped at 100. Results are ordered newest first and include actor, entity, timestamp, before/after values, and reason. Authentication events remain in the separate `auth_event` store and are not exposed through this business audit endpoint. There are no audit edit or delete routes.
