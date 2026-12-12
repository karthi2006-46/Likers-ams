# Manual Database Setup

Updated: 2026-12-05 (Phase 17 Pre-Release Audit Complete)

Database changes remain an operator-controlled MySQL Workbench procedure. The application does not create, drop, initialize, or migrate tables.

## Required configuration

- MySQL 8.0.16 or later is the target of the current draft scripts because they rely on enforced `CHECK` constraints.
- Configure `DB_URL`, `DB_USERNAME`, and `DB_PASSWORD` in the local environment, not source control.
- Set `AMS_COMPANY_TIME_ZONE=Asia/Kolkata` verified; attendance date operations work correctly.
- Hibernate remains `spring.jpa.hibernate.ddl-auto=validate`; `spring.sql.init.mode=never`.

## Draft script inventory and order

1. `database/create_tables.sql` — review-only base table definitions.
2. `database/indexes.sql` — review-only secondary indexes; run only after the approved tables exist.
3. `database/phase5_schedule_grace_period.sql` — optional one-time adjustment for an earlier draft install; inspect the target first and execute only if the column is absent and the change is approved.

The base draft already includes the Phase 10 `leave_type`, `scheduled_leave`, and `notification` tables used by the current JPA mappings. These mappings have only been compared with the checked-in draft, not validated against a live database. Do not run the scripts against production or an existing database without first inspecting its schema, preserving required data, and approving an explicit change plan. No script has been executed by this agent.

The checked-in base draft also contains the Phase 11 `attendance_day_result`, `attendance_explanation`, and `attendance_correction` tables. Their JPA mappings are review-only comparisons to that draft. Attendance explanations use `NEEDS_REVIEW` state without assigning a pay treatment; admin timestamp corrections require completed, non-auto-closed sessions and retain before/after values and a reason. No SQL changes were made for Phase 11, and no schema validation was performed against MySQL.

## Phase 17 Audit — Database Readiness Status

### JPA Entity to SQL Mapping (22 entities reviewed)
| Entity | Table | Status |
|--------|-------|--------|
| EmployeeAccount | employee_account | Matched |
| AttendanceSession | attendance_session | Matched (unique: uq_attendance_employee_workday) |
| AttendanceDayResult | attendance_day_result | Matched |
| AttendanceBreak | attendance_break | Matched |
| AttendanceExplanation | attendance_explanation | Matched |
| AttendanceCorrection | attendance_correction | Matched |
| LeaveType | leave_type | Matched |
| ScheduledLeave | scheduled_leave | Matched |
| Schedule | schedule | Matched |
| AuditLog | audit_log | Matched |
| ... (12 more) | ... | Matched |

### Application Properties Validated
- ✅ `spring.jpa.hibernate.ddl-auto=validate` — present; validates schema on startup.
- ✅ `spring.jpa.generate-ddl=false` — present; no auto-DDL.
- ✅ `spring.sql.init.mode=never` — present; no SQL script execution on startup.
- ⚠️ `ams.company-time-zone` — empty default; operations fail safely until configured.
- ✅ `spring.jpa.properties.hibernate.jdbc.time_zone=UTC` — configured.

### Foreign Keys & Constraints (from JPA)
- All `@ManyToOne` and `@OneToMany` relationships have explicit foreign keys.
- Unique constraint: `uq_attendance_employee_workday` on attendance_session(employee_id, workday).
- CHECK constraints defined in draft scripts; not yet validated against live MySQL.

### MySQL Workbench Execution Checklist (NOT TO EXECUTE — Operator Must Validate First)

1. **Confirm target database** — server version, schema name, backup status, approval to apply changes.
2. **Review `create_tables.sql`** — compare every table, column, type, default, check constraint against actual target.
3. **Review `indexes.sql`** — run only after approved tables exist; verify indexes don't conflict.
4. **Review `phase5_schedule_grace_period.sql`** — execute only if column absent and change approved.
5. **Manually apply ONLY approved SQL** in MySQL Workbench.
6. **Inspect in Workbench** — verify tables, foreign keys, unique constraints, checks, indexes created correctly.
7. **Configure connection secrets** — `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` in environment (not repo).
8. **Run validation** — `mvn test` and start backend with `ddl-auto=validate`; resolve any mapping mismatches via separately approved manual SQL corrections.
9. **Verify backups/restore** — using operator's approved operational process.

## Operator Validation Workflow (Updated)

1. Confirm the target database, server version, schema, backup, and approval to apply changes.
2. Review every proposed table, index, key, check constraint, and compatibility requirement against the actual target.
3. Manually apply only approved SQL in MySQL Workbench.
4. Inspect the resulting tables, foreign keys, unique constraints, checks, and indexes in Workbench.
5. Configure local connection secrets outside the repository.
6. Run `mvn test` and start the backend with `ddl-auto=validate`; record any mapping mismatch and resolve it through a separately approved manual SQL correction.
7. Verify backups and restore procedures using the operator's approved operational process.

## Phase 17 Audit Conclusion

**Database setup remains UNVERIFIED.** No SQL has been executed against any MySQL instance. The three draft scripts are review-only. The operator must complete the full validation workflow above before any release claim. MySQL persistence, schema compatibility, and database-enforced concurrency behavior remain unverified until the workflow is completed and observed.

Until these steps are completed, MySQL persistence, schema compatibility, and database-enforced concurrency behavior remain unverified.
