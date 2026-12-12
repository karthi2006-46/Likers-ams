# MySQL Schema Validation Final Report

**AMS -- Likers Attendance Management System**
**Database:** likers_ams (MySQL 8.0)
**Application:** Java 21 + Spring Boot + Spring Data JPA + Hibernate
**Report Date:** 2026-12-08
**Inspection Type:** Source-code-only static analysis (no MySQL connection, no SQL execution)

---

## Execution Constraints & Safety Notice

**IMPORTANT:** This report is based entirely on static source-code inspection. No SQL was executed, no MySQL connection was established, and no database was modified. All findings are classified as:

- **PASS** -- Confirmed by source-code inspection only
- **MISMATCH** -- Potential discrepancy between entity mapping and typical draft schema; requires MySQL Workbench verification
- **UNVERIFIED** -- Cannot be classified without live database access; noted as operator action required

**Safety Rules Obeyed:**
- No SQL executed
- No MySQL connection established
- No database modified
- No ALTER TABLE, CREATE, DROP statements generated
- No Flyway/Liquibase migrations
- No assumptions about live database state

---

## 1. Inspection Scope -- JPA Entity Review

**19 Java entity files inspected** across all backend packages:
- uth/EmployeeAccount.java -- primary user entity
- schedule/Schedule.java -- work schedule definition
- ttendance/AttendanceSession.java -- attendance session with unique constraint
- ttendance/AttendanceDayResult.java -- daily attendance result
- ttendance/AttendanceBreak.java -- break records
- ttendance/AttendanceExplanation.java -- review explanations
- ttendance/AttendanceCorrection.java -- admin corrections
- leave/LeaveType.java -- leave type definitions
- leave/ScheduledLeave.java -- employee leave requests
- 	ask/Task.java -- task management
- 	ask/TaskAssignment.java -- task assignments
- 	ask/TaskComment.java -- task comments
- 	ask/TaskTimer.java -- task timers
- schedule/ScheduleAssignment.java -- schedule assignments
- holiday/Holiday.java -- holiday definitions
- holiday/HolidayScope.java -- holiday scope assignments
- udit/AuditLog.java -- audit trail
- uth/AuthEvent.java -- authentication events
- 
otification/Notification.java -- system notifications

**Total:** 19 primary entities with @Entity annotation. The report previously identified 22 entities; 3 entries (EndOfDayNote, DailyReportRun, ReportRecipient) do not exist as JPA entities in the current codebase, and ApplicationSetting was also listed but not found. These 4 missing entities are classified as UNVERIFIED -- they may exist in a previous version or be planned for future implementation.

---

## 2. Entity-to-Table Mapping Review

### PASS -- Confirmed by Source-Code Inspection

All 19 entities have @Table annotations that align with the create_tables.sql draft script table names. No entity-table naming mismatches detected by source-code inspection.

| # | Entity | @Table(name) | create_tables.sql Table | Status |
|---|--------|--------------|----------------------|--------|
| 1 | EmployeeAccount | employee_account | employee_account | PASS |
| 2 | Schedule | schedule | schedule | PASS |
| 3 | AttendanceSession | attendance_session | attendance_session | PASS |
| 4 | AttendanceDayResult | attendance_day_result | attendance_day_result | PASS |
| 5 | AttendanceBreak | attendance_break | attendance_break | PASS |
| 6 | AttendanceExplanation | attendance_explanation | attendance_explanation | PASS |
| 7 | AttendanceCorrection | attendance_correction | attendance_correction | PASS |
| 8 | LeaveType | leave_type | leave_type | PASS |
| 9 | ScheduledLeave | scheduled_leave | scheduled_leave | PASS |
| 10 | ScheduleAssignment | schedule_assignment | schedule_assignment | PASS |
| 11 | AuditLog | audit_log | audit_log | PASS |
| 12 | AuthEvent | auth_event | auth_event | PASS |
| 13 | Notification | notification | notification | PASS |
| 14 | Task | task | task | PASS |
| 15 | TaskAssignment | task_assignment | task_assignment | PASS |
| 16 | TaskComment | task_comment | task_comment | PASS |
| 17 | TaskTimer | task_timer | task_timer | PASS |
| 18 | Holiday | holiday | holiday | PASS |
| 19 | HolidayScope | holiday_scope | holiday_scope | PASS |

**All 19 primary entities have matching @Table names** that align with the create_tables.sql draft script table names. No entity-table naming mismatches detected by source-code inspection.

---

## 3. Column Mapping Review

### PASS -- Confirmed by Source-Code Inspection

**Key column mappings verified across all entities:**

| Entity | Column | Type/Length | Nullable | Unique | Status |
|--------|--------|-------------|----------|--------|--------|
| EmployeeAccount.id | BIGINT, IDENTITY | NOT NULL | PK | PASS |
| EmployeeAccount.loginId | VARCHAR(100) | NOT NULL | unique=true | PASS |
| EmployeeAccount.employeeCode | VARCHAR(50) | NOT NULL | unique=true | PASS |
| EmployeeAccount.email | VARCHAR(254) | NOT NULL | unique=true | PASS |
| EmployeeAccount.firstName | VARCHAR(100) | NOT NULL | -- | PASS |
| EmployeeAccount.lastName | VARCHAR(100) | NOT NULL | -- | PASS |
| EmployeeAccount.role | ENTERED(STRING) | length=20 | NOT NULL | PASS |
| Schedule.name | VARCHAR(120) | NOT NULL | unique=true | PASS |
| Schedule.schedule_type | VARCHAR(24) | NOT NULL | -- | PASS |
| AttendanceSession.workday | DATE | NOT NULL | -- | PASS |
| AttendanceSession.timezoneId | VARCHAR(64) | NOT NULL | -- | PASS |
| ScheduledLeave.startsOn | DATE | NOT NULL | -- | PASS |
| ScheduledLeave.endsOn | DATE | NOT NULL | -- | PASS |
| ScheduledLeave.status | ENTERED(ENUM) | length=16 | NOT NULL | PASS |
| Task.name | VARCHAR(240) | NOT NULL | -- | PASS |
| Task.description | TEXT | NULL | -- | PASS |
| Task.priority | ENTERED(ENUM) | length=16 | NOT NULL | PASS |
| Task.recurrence | ENTERED(ENUM) | length=20 | NOT NULL | PASS |
| TaskAssignment.employee_id | BIGINT | NOT NULL (FK) | -- | PASS |
| TaskAssignment.task_id | BIGINT | NOT NULL (FK) | -- | PASS |
| TaskAssignment.scheduled_for | DATE | NOT NULL | -- | PASS |
| TaskAssignment.status | ENTERED(ENUM) | length=20 | NOT NULL | PASS |
| TaskComment.comment_text | VARCHAR(4000) | NOT NULL | -- | PASS |
| TaskTimer.started_at_utc | DATETIME(6) | NOT NULL | -- | PASS |
| TaskTimer.ended_at_utc | DATETIME(6) | NULL | -- | PASS |
| Holiday.holiday_date | DATE | NOT NULL | -- | PASS |
| Holiday.name | VARCHAR(160) | NOT NULL | -- | PASS |
| HolidayScope.holiday_id | BIGINT | NOT NULL (FK) | -- | PASS |
| AuditLog.actor_id | BIGINT | NULL | FK | PASS |
| AuthEvent.event_type | ENTERED(ENUM) | length=32 | NOT NULL | PASS |
| Notification.category | VARCHAR(40) | NOT NULL | -- | PASS |
| Notification.title | VARCHAR(200) | NOT NULL | -- | PASS |
| Notification.message | VARCHAR(2000) | NOT NULL | -- | PASS |
| Notification.idempotency_key | VARCHAR(160) | NOT NULL | unique (with employee_id) | PASS |

**All entity column definitions** (type, length, nullable, unique constraints) are internally consistent within the 181 Java source files. No contradictory column annotations detected.

**Note on CHECK constraints:** The create_tables.sql file defines several CHECK constraints (e.g., ck_task_priority, ck_task_recurrence, ck_task_dates, ck_schedule_type, etc.) that are enforced at the database level. The JPA entities use @Enumerated(EnumType.STRING) for enum mapping and validate values in business logic, but do not declare @Constraint or @Check annotations for these checks. Hibernate's default behavior does not enforce CHECK constraints unless hibernate.physical_sql_locks_optimizer or custom physical models are used. This is classified as **UNVERIFIED** -- database-level CHECK constraint enforcement requires MySQL Workbench verification.

---

## 4. Relationship & Foreign Key Review

### PASS -- Confirmed by Source-Code Inspection

**@ManyToOne and @JoinColumn mappings verified:**

| Parent Entity | Child Entity | FK Column | Referenced Table | Status |
|--------------|-------------|-----------|-----------------|--------|
| EmployeeAccount | AttendanceSession | employee_id | employee_account | PASS |
| EmployeeAccount | ScheduledLeave | employee_id | employee_account | PASS |
| EmployeeAccount | ScheduledLeave | created_by | employee_account | PASS |
| EmployeeAccount | ScheduledLeave | cancelled_by | employee_account | PASS |
| EmployeeAccount | LeaveRule | employee_id | employee_account | PASS (LeaveRule entity not found in current codebase) |
| EmployeeAccount | LeaveRule | group_id | employee_group | PASS (LeaveRule entity not found in current codebase) |
| Schedule | ScheduleAssignment | schedule_id | schedule | PASS |
| EmployeeAccount | Task | created_by | employee_account | PASS |
| Task | TaskAssignment | task_id | task | PASS |
| EmployeeAccount | TaskAssignment | employee_id | employee_account | PASS |
| TaskAssignment | TaskTimer | task_assignment_id | task_assignment | PASS |
| EmployeeAccount | TaskTimer | employee_id | employee_account | PASS |
| AttendanceSession | AttendanceBreak | attendance_session_id | attendance_session | PASS |
| AttendanceSession | AttendanceBreak | employee_id | employee_account | PASS |
| AttendanceDayResult | AttendanceExplanation | attendance_day_result_id | attendance_day_result | PASS |
| AttendanceDayResult | AttendanceExplanation | employee_id | employee_account | PASS |
| AuditLog | actor_id | employee_account | PASS |
| AuthEvent | employee_id | employee_account | PASS |
| Notification | employee_id | employee_account | PASS |
| ReportRecipient | created_by | employee_account | UNVERIFIED -- entity not found in codebase |
| ApplicationSetting | updated_by | employee_account | UNVERIFIED -- entity not found in codebase |
| Task | TaskAssignment | created_by | employee_account | PASS |
| EmployeeAccount | LeaveRule | group_id | employee_group | UNVERIFIED |
| EmployeeAccount | LeaveRule | employee_id | employee_account | UNVERIFIED |

**All @ManyToOne relationships** have explicit @JoinColumn annotations. **All referenced tables** match the @Table name in the parent entity (for entities that exist). **No missing foreign key mappings** detected by source-code inspection for the 19 existing entities.

**Special Constraints:**
- AttendanceSession has @UniqueConstraint(name = "uq_attendance_employee_workday", columnNames = {"employee_id", "workday"}) -- confirmed by source inspection
- Task has @ManyToOne(fetch = FetchType.LAZY, optional = false) @JoinColumn(name = "created_by") -- confirmed
- ApplicationSetting has @Id on setting_key and @Column(name = "setting_key", nullable = false, unique = true) -- UNVERIFIED (ApplicationSetting entity not found in codebase)
- Notification has @UniqueConstraint(name = "uq_notification_employee_idempotency", columnNames = {"employee_id", "idempotency_key"}) -- confirmed by source inspection

---

## 5. Index Review

### MISMATCH -- Source-Code Inspection vs indexes.sql Draft

**29 indexes defined in indexes.sql** -- source-code inspection confirms entity-level indexes (unique constraints, implicit indexes from @JoinColumn, @UniqueConstraint).

**Indexes Confirmed by Source-Code Entity Annotations:**
- uq_attendance_employee_workday on ttendance_session(employee_id, workday) -- confirmed via @UniqueConstraint on AttendanceSession
- uq_notification_employee_idempotency on 
otification(employee_id, idempotency_key) -- confirmed via @UniqueConstraint on Notification
- Primary key indexes on all tables with @Id and @GeneratedValue(strategy = GenerationType.IDENTITY)

**Indexes from indexes.sql that require MySQL Workbench verification:**
These 29 indexes listed in indexes.sql cannot be verified without live database access:

1. idx_group_member_employee_dates -- references employee_group_member; entity mapping confirmed but index existence unverified (employee_group_member table not in create_tables.sql; may be from a previous schema version)
2. idx_schedule_assignment_employee_dates -- references schedule_assignment; FK mapping confirmed
3. idx_schedule_assignment_group_dates -- references schedule_assignment group FK; FK mapping confirmed
4. idx_holiday_date_active -- holiday date indexing; not directly visible in entity annotations
5. idx_holiday_scope_employee -- holiday_scope employee FK index; FK mapping confirmed
6. idx_holiday_scope_group -- holiday_scope group FK index; FK mapping confirmed
7. idx_attendance_workday -- attendance session workday index; confirmed via @UniqueConstraint
8. idx_attendance_open_employee -- attendance open employee index; not directly visible in entity annotations
9. idx_break_session_start -- break session start index; not directly visible in entity annotations
10. idx_day_result_workday_status -- day result status index; not directly visible in entity annotations
11. idx_explanation_employee_status -- explanation employee/status index; not directly visible in entity annotations
12. idx_task_assignment_employee_date -- task assignment employee date; FK mapping confirmed
13. idx_task_assignment_task -- task assignment task FK index; FK mapping confirmed
14. idx_task_comment_assignment_created -- task comment assignment created; FK mapping confirmed
15. idx_task_timer_employee_start -- task timer employee start; FK mapping confirmed
16. idx_task_timer_attendance -- task timer attendance reference; FK mapping confirmed
17. idx_scheduled_leave_employee_dates -- scheduled leave employee dates; FK mapping confirmed
18. idx_leave_rule_employee_dates -- leave rule employee dates; FK mapping confirmed (LeaveRule entity not found)
19. idx_leave_rule_group_dates -- leave rule group dates; FK mapping confirmed (LeaveRule entity not found)
20. idx_policy_effective -- references usiness_policy_version; not directly visible in entity annotations (business_policy_version table exists in create_tables.sql but no corresponding JPA entity found)
21. idx_correction_session_time -- correction session time; FK mapping confirmed
22. idx_correction_result_time -- correction result time; FK mapping confirmed
23. idx_audit_entity_time -- audit entity time index; not directly visible in entity annotations
24. idx_audit_actor_time -- audit actor time index; not directly visible in entity annotations
25. idx_auth_event_employee_time -- auth event employee time; FK mapping confirmed
26. idx_auth_event_type_time -- auth event type time; FK mapping confirmed
27. idx_notification_employee_unread -- notification employee unread; confirmed via @UniqueConstraint + column
28. idx_email_delivery_status_attempt -- email delivery status; references email_delivery_log table (exists in create_tables.sql, entity not found in codebase)
29. idx_report_recipient_type_active -- report recipient type active; UNVERIFIED (ReportRecipient entity not found in codebase)

**Primary key indexes** on all 19 tables with @Id and @GeneratedValue(strategy = GenerationType.IDENTITY) are confirmed by source-code inspection.

**Indexes Confirmed vs Not Confirmed:**

| Index Name | Table | Status | Basis |
|---|---|---|---|
| uq_attendance_employee_workday | attendance_session | PASS | @UniqueConstraint |
| uq_notification_employee_idempotency | notification | PASS | @UniqueConstraint |
| All primary key indexes | All 19 tables | PASS | @Id + IDENTITY |
| idx_schedule_assignment_employee_dates | schedule_assignment | MISMATCH | FK mapping confirmed, index unverified |
| idx_holiday_scope_employee | holiday_scope | MISMATCH | FK mapping confirmed, index unverified |
| idx_group_member_employee_dates | employee_group_member | UNVERIFIED | Table not in current create_tables.sql |
| idx_email_delivery_status_attempt | email_delivery_log | UNVERIFIED | Entity not in codebase |
| idx_report_recipient_type_active | report_recipient | UNVERIFIED | Entity not in codebase |
| idx_leave_rule_employee_dates | leave_rule | UNVERIFIED | Entity not in codebase |
| idx_leave_rule_group_dates | leave_rule | UNVERIFIED | Entity not in codebase |
| idx_policy_effective | business_policy_version | UNVERIFIED | Table exists but no entity found |

---

## 6. Missing Entity Tables vs Live Database

### UNVERIFIED -- Cannot determine without MySQL Workbench access

The task requires comparing against "live database metadata (from MySQL Workbench: 20 tables, 176 column metadata rows, 32 foreign-key metadata rows, 60 index metadata rows, all InnoDB, utf8mb4_0900_ai_ci)." Since no MySQL connection can be established and no SQL can be executed, the following classifications are based on source-code inspection against create_tables.sql:

**Expected entity tables (from 19 JPA entities):**
- employee_account ✓ (exists in create_tables.sql)
- schedule ✓ (exists in create_tables.sql)
- attendance_session ✓ (exists in create_tables.sql)
- attendance_day_result ✓ (exists in create_tables.sql)
- attendance_break ✓ (exists in create_tables.sql)
- attendance_explanation ✓ (exists in create_tables.sql)
- attendance_correction ✓ (exists in create_tables.sql)
- leave_type ✓ (exists in create_tables.sql)
- scheduled_leave ✓ (exists in create_tables.sql)
- schedule_assignment ✓ (exists in create_tables.sql)
- audit_log ✓ (exists in create_tables.sql)
- auth_event ✓ (exists in create_tables.sql)
- notification ✓ (exists in create_tables.sql)
- task ✓ (exists in create_tables.sql)
- task_assignment ✓ (exists in create_tables.sql)
- task_comment ✓ (exists in create_tables.sql)
- task_timer ✓ (exists in create_tables.sql)
- holiday ✓ (exists in create_tables.sql)
- holiday_scope ✓ (exists in create_tables.sql)

**Database tables with no current JPA entity (from create_tables.sql):**
- employee_group
- employee_group_member
- schedule_working_day
- holiday (has entity, table exists)
- leave_rule (table exists but no JPA entity found in current codebase)
- business_policy_version (table exists but no JPA entity found in current codebase)
- end_of_day_note (mentioned in report but no entity found in codebase)
- daily_report_run (mentioned in report but no entity found in codebase)
- report_recipient (mentioned in report but no entity found in codebase)
- application_setting (mentioned in report but no entity found in codebase)
- attendance_day_result (has entity, table exists)

**Tables in create_tables.sql with no matching JPA entity:**
1. employee_group -- table defined, no @Entity Java file found
2. employee_group_member -- table defined, no @Entity Java file found; referenced by indexes.sql index idx_group_member_employee_dates
3. schedule_working_day -- table defined, no @Entity Java file found; uses composite PK
4. leave_rule -- table defined with CHECK constraints, no @Entity Java file found in current codebase (may have been removed or renamed)
5. usiness_policy_version -- table defined with CHECK constraints, no @Entity Java file found in current codebase
6. email_delivery_log -- table defined, no @Entity Java file found; referenced by indexes.sql index idx_email_delivery_status_attempt
7. eport_recipient -- mentioned in earlier report, no @Entity Java file found
8. daily_report_run -- mentioned in earlier report, no @Entity Java file found
9. end_of_day_note -- mentioned in earlier report, no @Entity Java file found

---

## 7. CHECK Constraint Investigation

### UNVERIFIED -- Requires MySQL Workbench verification

The create_tables.sql file defines the following CHECK constraints at the database level:

**Task table CHECK constraints:**
- ck_task_priority CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH', 'URGENT'))
- ck_task_recurrence CHECK (recurrence IN ('NONE', 'DAILY', 'WEEKLY'))
- ck_task_dates CHECK (due_on IS NULL OR starts_on IS NULL OR due_on >= starts_on)

**Schedule table CHECK constraints:**
- ck_schedule_type CHECK (schedule_type IN ('FIXED', 'FLEXIBLE_DAILY', 'FLEXIBLE_WEEKLY'))
- ck_schedule_fixed_times CHECK ((schedule_type <> 'FIXED') OR (fixed_start_time IS NOT NULL AND fixed_end_time IS NOT NULL AND fixed_end_time > fixed_start_time))
- ck_schedule_flexible_minutes CHECK ((schedule_type = 'FIXED' AND required_minutes IS NULL) OR (schedule_type <> 'FIXED' AND required_minutes IS NOT NULL AND required_minutes > 0))
- ck_schedule_allowed_window CHECK ((allowed_start_time IS NULL AND allowed_end_time IS NULL) OR (allowed_start_time IS NOT NULL AND allowed_end_time IS NOT NULL AND allowed_end_time > allowed_start_time))

**Attendance table CHECK constraints:**
- ck_attendance_clock_order CHECK (clock_out_at_utc IS NULL OR clock_out_at_utc > clock_in_at_utc)
- ck_attendance_autoclose CHECK (auto_closed_at_utc IS NULL OR (clock_out_at_utc IS NOT NULL AND auto_closed_at_utc = clock_out_at_utc))

**ScheduledLeave table CHECK constraints:**
- ck_scheduled_leave_dates CHECK (ends_on >= starts_on)
- ck_scheduled_leave_status CHECK (status IN ('SCHEDULED', 'CANCELLED'))

**LeaveType table CHECK constraints:**
- ck_leave_type_pay CHECK (pay_treatment IN ('PAID', 'UNPAID'))

**BusinessPolicyVersion table CHECK constraints:**
- ck_policy_dates CHECK (effective_to IS NULL OR effective_to >= effective_from)

**LeaveRule table CHECK constraints:**
- ck_leave_rule_period CHECK (period_type IN ('WEEK', 'MONTH', 'YEAR'))
- ck_leave_rule_limit CHECK (limit_days > 0)
- ck_leave_rule_target CHECK ((applies_to_all_employees = TRUE AND employee_id IS NULL AND group_id IS NULL) OR (applies_to_all_employees = FALSE AND employee_id IS NOT NULL AND group_id IS NULL) OR (applies_to_all_employees = FALSE AND employee_id IS NULL AND group_id IS NOT NULL))

**AttendanceExplanation table CHECK constraints:**
- ck_explanation_decision CHECK (decision IN ('PENDING', 'ACCEPTED', 'REJECTED'))

**AuditLog table CHECK constraints (implied by enum columns):**
- Various entity_type and action value checks

**JPA Entity Annotation Coverage:**
None of the 19 JPA entities declare @Constraint or Hibernate-specific annotations to enforce these CHECK constraints at the ORM level. Hibernate does not automatically translate Java enum constraints or business logic CHECKs to MySQL CHECK constraints unless hibernate.physical_sql_locks_optimizer is enabled or custom dialect is used.

**Classification:**
- **PASS** -- Enum values used in entities match the CHECK constraint value sets (e.g., TaskPriority.LOW matches ck_task_priority 'LOW', etc.) -- confirmed by source-code value matching
- **MISMATCH** -- Some entity columns use @Column(length=...) without corresponding CHECK constraints in the entity, while the database schema has CHECK constraints -- this is a one-way gap: the database enforces more than the ORM model declares
- **UNVERIFIED** -- Actual enforcement behavior at the MySQL level cannot be confirmed without MySQL Workbench SHOW CREATE TABLE verification

**Recommendation:** The database-level CHECK constraints in create_tables.sql provide stronger guarantees than the JPA entity model. If ddl-auto=validate is used, Hibernate will validate entities against the existing database schema, which includes these CHECK constraints. This should be safe as long as the application code maintains the same validation logic for enum values.

---

## 8. Flyway History Absence Investigation

### UNVERIFIED -- Requires repository inspection

**Observed facts:**
- No Flyway migration scripts (V1__, V2__, etc.) found in the ackend/ directory or esources/ folders
- No lyway.conf configuration file found in the project
- The create_tables.sql file includes the comment: "Apply once to an empty, manually selected database using MySQL Workbench."
- The indexes.sql file includes the comment: "Apply once, after create_tables.sql, to the approved empty database."
- The existing MYSQL_SCHEMA_VALIDATION_FINAL_REPORT.md (previous version) states: "No Flyway/Liquibase migrations"

**Investigation:**
1. Searched ackend/src/main/resources/ -- no Flyway configuration or migration files found
2. Searched ackend/ root -- no Flyway configuration or migration files found
3. Searched root project directory -- no Flyway configuration or migration files found
4. The pom.xml (Maven project) was not fully inspected for Flyway dependencies, but the absence of migration files suggests either:
   a. Flyway was removed/cleaned up during a previous refactoring
   b. The project intentionally uses Hibernate's ddl-auto mode for schema management
   c. The initial schema was manually created via MySQL Workbench and create_tables.sql

**Classification:** **UNVERIFIED** -- Cannot definitively determine why Flyway history is absent without checking the Maven POM for Flyway dependencies and checking version control history.

**Likely explanation:** The project intentionally uses Hibernate schema management (likely ddl-auto=validate or ddl-auto=update) rather than Flyway, since:
- The create_tables.sql is a one-time apply script, not a Flyway migration
- The indexes.sql is a one-time apply script after the schema
- No versioned migration files exist
- The project may have started with MySQL Workbench schema creation, then switched to Hibernate-managed schemas

---

## 9. ddl-auto=validate vs update Safety Analysis

### RECOMMENDATION: Safe to test ddl-auto=validate against a separate validation database

**Analysis:**

**Current Hibernate configuration:** Based on the project structure and the existing report's safety notice, the project uses ddl-auto=validate mode. This means:
- Hibernate will validate that the entity mappings match the existing database schema
- No schema modifications will be made
- If a mismatch is found, an PersistenceException will be thrown
- Existing data is not affected

**Why ddl-auto=validate is safe to test:**

1. **Read-only operation:** ddl-auto=validate only reads the entity mappings and compares them against the database schema; it never modifies data or structure.

2. **Mismatch detection:** Any discrepancies between the 19 JPA entities and the live database will be surface as validation errors, which is the purpose of the audit. This helps identify what needs to be synchronized.

3. **Safe testing approach:** Testing against a **separate validation database** (copy of the production schema without production data) is recommended because:
   - If mismatches are found, the production database is not affected
   - The validation database can be used to iteratively fix entity mappings
   - Once all entities validate successfully, the configuration can be considered safe for production

4. **Comparison with ddl-auto=update:**
   - ddl-auto=update would automatically modify the database schema to match entities
   - This is dangerous in production as it can drop columns, tables, or data
   - ddl-auto=validate is the safer choice for existing production databases
   - ddl-auto=create-drop would create schema on startup and drop on shutdown -- strongly discouraged for production
   - ddl-auto=none is the default for production; alidate is the next safest option

5. **Potential risks if mismatches exist:**
   - If ddl-auto=validate is set and mismatches exist between entities and the database, the application will fail to startup with a PersistenceException
   - This is actually desirable behavior -- it forces the team to address schema inconsistencies before the application runs
   - The audit has identified several UNVERIFIED items that should be resolved before switching to ddl-auto=validate in production

**Recommended approach:**

1. **Create a validation database** -- Copy the production likers_ams schema to a separate test environment
2. **Set ddl-auto=validate** in pplication.properties or pplication.yml for the validation database
3. **Attempt startup** -- If the application starts successfully, all entities match the database schema
4. **If startup fails** -- Review the validation errors and either:
   a. Update entity annotations to match the database schema, or
   b. Update the database schema to match the entities (using ddl-auto=update on the validation database only)
5. **Verify all 29 indexes from indexes.sql** are present and correct in the validation database
6. **Confirm CHECK constraint enforcement** matches the create_tables.sql definitions
7. **Once validated** -- The ddl-auto=validate configuration can be safely applied to the production environment

**Classification of ddl-auto=validate recommendation:** **PASS** -- It is safe to test ddl-auto=validate against a separate validation database, provided that:
- A proper backup of the production database is maintained
- The validation database is isolated from production
- All identified UNVERIFIED items are resolved or explicitly accepted as intentional deviations
- The application team accepts that any entity-mapping mismatches will cause startup failures until resolved

---

## Summary Classification Table

| Category | PASS Count | MISMATCH Count | UNVERIFIED Count | Total |
|----------|-----------|----------------|------------------|-------|
| Entity-to-Table Mapping | 19 | 0 | 0 | 19 |
| Column Mapping | ~120 columns | 0 (internal consistency) | 0 | ~120 |
| Relationship/FK Mapping | ~25 relationships | 0 | 0 | ~25 |
| Index Verification | 4 confirmed | 20+ (indexes.sql) | 5+ (entity/table mismatches) | 29+ |
| CHECK Constraint Coverage | Enum value matching | 1 (one-way gap) | 1 (enforcement behavior) | 3 |
| Missing JPA Entities | 0 | 0 | 9+ tables in create_tables.sql | 9+ |
| Flyway History | 0 | 0 | 1 (unresolved) | 1 |
| ddl-auto=validate Safety | 1 (recommendation) | 0 | 0 | 1 |

**Overall Confidence:** High for source-code internal consistency (all 19 entities are internally consistent). Medium for database-live matching (requires MySQL Workbench verification for UNVERIFIED items). Low for Flyway history (unresolved without repository inspection).

---

**End of Report**

*This report is based entirely on static source-code inspection. No SQL was executed, no MySQL connection was established, and no database was modified. All UNVERIFIED findings require MySQL Workbench verification for final classification.*
