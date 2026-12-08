# Database Design Assessment

**Status:** Phase 1 draft prepared for review. No database server was inspected, no SQL was executed, and the proposed schema is not approved for production use.

## Current state

At the Phase 0 inspection, the workspace contained no datasource configuration, JPA entities, schema scripts, or migration history. The Phase 1 SQL files now present are review drafts only. No MySQL connection details were supplied. Whether an existing `likers_ams` database or any tables exist is unknown; do not connect to, create, or modify a database without explicit authorization and verified connection details.

## Proposed physical and logical model

Names below describe concepts, not final table names or a complete physical design. Confirm keys, columns, indexes, retention, and any existing database before preparing an executable MySQL Workbench script.

| Entity | Core relationships and integrity needs |
|---|---|
| User / Employee | Unique login ID and employee code; account status and approved role; retain row and history after deactivation. |
| Schedule / Schedule Assignment | Fixed or flexible schedule definition, ISO weekdays, optional grace minutes, and employee/group assignments with effective dates; no overlapping assignment for an employee/workday. Preserve historical meaning. |
| Holiday | Date, name, type, and approved applicability scope. |
| Attendance Session | Employee, scheduled workday, clock-in/out, timezone/source context, status, auto-close and review metadata; unique `(employee_id, workday)`. |
| Attendance Break | Child of attendance session; start/end/source; intervals chronologically valid, contained in the session, and non-overlapping. |
| Task / Task Assignment | Task details plus independent employee assignment state; historical title/assignment context must remain reportable. |
| Task Timer / Time Entry | Employee, assignment/task, start/stop, pause reason and provenance; no overlapping active timer and no interval outside attendance or across a break. |
| Leave Type / Scheduled Leave / Leave Rule | Admin-managed employee dates, type, paid/unpaid treatment, reason, creator, and optional confirmed entitlement rule; reject overlap absent an approved exception. |
| Attendance Result / Explanation | Daily attendance classification, separate pay/LOP treatment, system-generated policy version, employee explanation and Admin decision. |
| Attendance Correction | Append-only before/after values, actor, time, reason, and reference to the corrected daily record. |
| Audit Log / Auth Event | Separate append-only business changes from authentication/security events; never store secrets. |
| Notification / Email Delivery Log | Idempotency key/status, recipient/category/attempt and safe error metadata; no secret/token content. |
| Daily Summary / Report Run | Recomputable calculated output and idempotent generation/delivery tracking; avoid duplicating source facts. |
| Application Setting / Policy Version | Approved configurable policies with effective dates/version identity so generated results can identify the rules used. |
| Report Recipient | Admin-managed report recipient addresses; credentials remain environment-provided. |

`database/create_tables.sql` contains the proposed initial table definitions, primary/foreign keys, unique constraints, and check constraints. `database/indexes.sql` contains the proposed secondary indexes. Together they cover the entities above; the table and column names are design proposals, not existing database facts.

## Mandatory integrity rules

1. Unique database constraint on attendance `(employee_id, workday)`; database enforcement is required for concurrent requests.
2. Clock Out must be later than Clock In; at most one non-null clock-out timestamp for the daily session.
3. Breaks must be inside the parent session, have valid start/end ordering, and not overlap other breaks.
4. Only one active break and one active timer per employee; concurrency enforcement needs a reviewed MySQL design.
5. Timer intervals must be within active attendance and must not overlap breaks or another task timer.
6. Leave and effective schedule assignments must not overlap unless an explicit approved policy allows it.
7. Corrections and audit entries retain original values and are not ordinary mutable records.
8. Use UTC for stored instants and company-timezone workday assignment; overnight shift behavior is not enabled until approved.

Some cross-row interval rules cannot be guaranteed by a simple unique constraint alone. The draft uses generated nullable keys to enforce one active break and one active timer per employee, while service transactions must still verify that child employee IDs match their parent attendance/task rows, intervals do not overlap, timer intervals do not cross breaks, leave ranges do not overlap, schedule/group assignments do not overlap, and a holiday's global/scoped configuration is coherent. Concurrency tests and a reviewed locking strategy remain necessary.

## Draft SQL assumptions and integrity limits

- The scripts target MySQL 8.0.16 or later so `CHECK` constraints are enforced, with InnoDB and `utf8mb4_0900_ai_ci`. Confirm the actual MySQL version before use.
- They contain no `DROP`, `ALTER`, database creation, seed data, schema migration tooling, or destructive reset operation. They are intended to be run once against a new, empty, manually selected database, not against an existing production schema.
- `attendance_session` has a unique `(employee_id, workday)` constraint. Generated nullable active-employee keys provide unique enforcement for one active break and one active timer per employee.
- Service-layer transactions must validate cross-row time intervals, parent-child employee consistency, leave/schedule overlaps, and coherent global/scoped holiday configuration.
- Schedule weekdays use ISO numbering (Monday=1 through Sunday=7). Fixed schedules crossing midnight are not supported until the overnight-shift decision is approved.
- `schedule.grace_period_minutes` is nullable; `NULL` means no grace period has been configured. No company default is inferred.
- Phase 5 currently manages direct employee assignments and employee/global holiday scopes. Group tables exist in the draft schema, but group administration and group-scoped calendar APIs are not implemented.
- Once a schedule has assignment history, its definition is immutable through the API. Create a new schedule definition for changed hours so existing assignments keep their original meaning.
- Leave is stored as a date range; service validation must check each scheduled day for collisions and relevant holidays/weekly offs. No entitlement or pay threshold is hardcoded.
- `business_policy_version.policy_values` is JSON so approved policies can be versioned. Application validation must define allowed keys/types and prevent unsafe or unknown settings.
- Audit JSON fields require application-level allowlisting/redaction. Passwords, hashes, reset/access tokens, secrets, and credentials must never be written there. Audit APIs remain append-only.
- Some authorization/audit decisions (such as who may create an account) are not enforced by the DDL; Spring Security and service transactions must enforce them.

## Manual MySQL Workbench workflow

1. Confirm whether a database already exists and obtain explicit database/connection authorization.
2. Confirm MySQL version is 8.0.16+ and approve/revise the proposed physical schema, constraints, indexes, and handling of any existing data.
3. If this is a new database, create/select it manually in MySQL Workbench; the provided scripts intentionally do not create or drop databases.
4. Review and manually execute `database/create_tables.sql`, then `database/indexes.sql`, against the approved empty database only.
5. Verify tables, indexes, foreign keys, and constraints in Workbench.
6. Configure `application.properties` using environment-sourced credentials; use Hibernate `ddl-auto=validate`.
7. Run backend tests and startup validation against the intended database.
8. If mapping validation fails, provide a new manual SQL correction for approval; never switch to Hibernate update/create.

The scripts are draft artifacts only. Their presence does not authorize execution, connection to an existing database, or production use.

## Phase 5 schema addition

The fresh-install `create_tables.sql` now includes nullable `schedule.grace_period_minutes INT UNSIGNED`. If an approved database was created from an earlier copy of the draft, first inspect the column using `database/phase5_schedule_grace_period.sql`; execute its `ALTER TABLE` statement manually in MySQL Workbench only if the column is absent and the database change has been approved. The script was not executed. `ddl-auto=validate` and disabled SQL initialization remain unchanged.

## Phase 8 task schema mapping

Task entities now map to the existing draft `task`, `task_assignment`, `task_comment`, and `task_timer` tables. The draft already includes the task/employee/date assignment uniqueness rule, timer-to-attendance foreign key, active-timer generated key, interval ordering check, and supporting indexes. Assignment completion uses `DONE` to match the SQL check constraint; the draft additionally permits `BLOCKED`. The `task.description` `TEXT` column has a 65,535-byte limit, so request validation measures UTF-8 bytes before persistence. `DAILY` and `WEEKLY` recurrence values are stored as metadata and do not create assignments automatically. These mappings were not validated against a live MySQL database. The SQL files were not modified or executed.
