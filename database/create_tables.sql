-- LIKERS AMS - proposed initial table design for manual review only.
-- Target: MySQL 8.0.16+ (CHECK constraints enforced), InnoDB, utf8mb4.
-- Do not run until the schema, target database, and MySQL version are approved.
-- This file creates tables only; it does not create/drop a database or alter existing data.
-- Store all DATETIME(6) event instants as UTC. Workday DATE values use the approved company timezone.
-- Apply once to an empty, manually selected database using MySQL Workbench.

CREATE TABLE employee_account (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    login_id VARCHAR(100) NOT NULL,
    employee_code VARCHAR(50) NOT NULL,
    email VARCHAR(254) NOT NULL,
    first_name VARCHAR(100) NOT NULL,
    last_name VARCHAR(100) NOT NULL,
    department VARCHAR(100) NULL,
    designation VARCHAR(100) NULL,
    role VARCHAR(20) NOT NULL,
    password_hash VARCHAR(255) NOT NULL,
    must_change_password BOOLEAN NOT NULL DEFAULT TRUE,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    failed_login_count INT UNSIGNED NOT NULL DEFAULT 0,
    locked_until_utc DATETIME(6) NULL,
    created_at_utc DATETIME(6) NOT NULL,
    updated_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_employee_login_id UNIQUE (login_id),
    CONSTRAINT uq_employee_code UNIQUE (employee_code),
    CONSTRAINT uq_employee_email UNIQUE (email),
    CONSTRAINT ck_employee_role CHECK (role IN ('ADMIN', 'EMPLOYEE'))
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE employee_group (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    name VARCHAR(120) NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at_utc DATETIME(6) NOT NULL,
    updated_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_employee_group_name UNIQUE (name)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE employee_group_member (
    group_id BIGINT UNSIGNED NOT NULL,
    employee_id BIGINT UNSIGNED NOT NULL,
    effective_from DATE NOT NULL,
    effective_to DATE NULL,
    PRIMARY KEY (group_id, employee_id, effective_from),
    CONSTRAINT fk_group_member_group FOREIGN KEY (group_id) REFERENCES employee_group (id),
    CONSTRAINT fk_group_member_employee FOREIGN KEY (employee_id) REFERENCES employee_account (id),
    CONSTRAINT ck_group_member_dates CHECK (effective_to IS NULL OR effective_to >= effective_from)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE schedule (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    name VARCHAR(120) NOT NULL,
    schedule_type VARCHAR(24) NOT NULL,
    fixed_start_time TIME NULL,
    fixed_end_time TIME NULL,
    required_minutes INT UNSIGNED NULL,
    allowed_start_time TIME NULL,
    allowed_end_time TIME NULL,
    grace_period_minutes INT UNSIGNED NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at_utc DATETIME(6) NOT NULL,
    updated_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_schedule_name UNIQUE (name),
    CONSTRAINT ck_schedule_type CHECK (schedule_type IN ('FIXED', 'FLEXIBLE_DAILY', 'FLEXIBLE_WEEKLY')),
    CONSTRAINT ck_schedule_fixed_times CHECK (
        (schedule_type <> 'FIXED') OR
        (fixed_start_time IS NOT NULL AND fixed_end_time IS NOT NULL AND fixed_end_time > fixed_start_time)
    ),
    CONSTRAINT ck_schedule_flexible_minutes CHECK (
        (schedule_type = 'FIXED' AND required_minutes IS NULL) OR
        (schedule_type <> 'FIXED' AND required_minutes IS NOT NULL AND required_minutes > 0)
    ),
    CONSTRAINT ck_schedule_allowed_window CHECK (
        (allowed_start_time IS NULL AND allowed_end_time IS NULL) OR
        (allowed_start_time IS NOT NULL AND allowed_end_time IS NOT NULL AND allowed_end_time > allowed_start_time)
    )
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE schedule_working_day (
    schedule_id BIGINT UNSIGNED NOT NULL,
    day_of_week TINYINT UNSIGNED NOT NULL,
    PRIMARY KEY (schedule_id, day_of_week),
    CONSTRAINT fk_schedule_day_schedule FOREIGN KEY (schedule_id) REFERENCES schedule (id),
    CONSTRAINT ck_schedule_day_range CHECK (day_of_week BETWEEN 1 AND 7)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Exactly one assignment target is required. Service transactions must reject
-- overlapping effective assignments for an employee, including group membership.
CREATE TABLE schedule_assignment (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    schedule_id BIGINT UNSIGNED NOT NULL,
    employee_id BIGINT UNSIGNED NULL,
    group_id BIGINT UNSIGNED NULL,
    effective_from DATE NOT NULL,
    effective_to DATE NULL,
    created_by BIGINT UNSIGNED NOT NULL,
    created_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_schedule_assignment_schedule FOREIGN KEY (schedule_id) REFERENCES schedule (id),
    CONSTRAINT fk_schedule_assignment_employee FOREIGN KEY (employee_id) REFERENCES employee_account (id),
    CONSTRAINT fk_schedule_assignment_group FOREIGN KEY (group_id) REFERENCES employee_group (id),
    CONSTRAINT fk_schedule_assignment_actor FOREIGN KEY (created_by) REFERENCES employee_account (id),
    CONSTRAINT ck_schedule_assignment_target CHECK (
        (employee_id IS NOT NULL AND group_id IS NULL) OR
        (employee_id IS NULL AND group_id IS NOT NULL)
    ),
    CONSTRAINT ck_schedule_assignment_dates CHECK (effective_to IS NULL OR effective_to >= effective_from)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE holiday (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    holiday_date DATE NOT NULL,
    name VARCHAR(160) NOT NULL,
    holiday_type VARCHAR(40) NOT NULL,
    applies_globally BOOLEAN NOT NULL DEFAULT TRUE,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_by BIGINT UNSIGNED NOT NULL,
    created_at_utc DATETIME(6) NOT NULL,
    updated_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_holiday_actor FOREIGN KEY (created_by) REFERENCES employee_account (id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE holiday_scope (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    holiday_id BIGINT UNSIGNED NOT NULL,
    employee_id BIGINT UNSIGNED NULL,
    group_id BIGINT UNSIGNED NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_holiday_scope_holiday FOREIGN KEY (holiday_id) REFERENCES holiday (id),
    CONSTRAINT fk_holiday_scope_employee FOREIGN KEY (employee_id) REFERENCES employee_account (id),
    CONSTRAINT fk_holiday_scope_group FOREIGN KEY (group_id) REFERENCES employee_group (id),
    CONSTRAINT ck_holiday_scope_target CHECK (
        (employee_id IS NOT NULL AND group_id IS NULL) OR
        (employee_id IS NULL AND group_id IS NOT NULL)
    ),
    CONSTRAINT uq_holiday_scope_employee UNIQUE (holiday_id, employee_id),
    CONSTRAINT uq_holiday_scope_group UNIQUE (holiday_id, group_id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- One row per employee and scheduled workday is the database-level split-session guard.
CREATE TABLE attendance_session (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    employee_id BIGINT UNSIGNED NOT NULL,
    workday DATE NOT NULL,
    clock_in_at_utc DATETIME(6) NOT NULL,
    clock_out_at_utc DATETIME(6) NULL,
    timezone_id VARCHAR(64) NOT NULL,
    clock_in_source VARCHAR(40) NOT NULL,
    clock_out_source VARCHAR(40) NULL,
    auto_closed_at_utc DATETIME(6) NULL,
    auto_close_policy_version VARCHAR(80) NULL,
    needs_review BOOLEAN NOT NULL DEFAULT FALSE,
        attendance_day_status VARCHAR(20) NULL,
    review_reason VARCHAR(500) NULL,
    created_at_utc DATETIME(6) NOT NULL,
    updated_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_attendance_employee_workday UNIQUE (employee_id, workday),
    CONSTRAINT fk_attendance_employee FOREIGN KEY (employee_id) REFERENCES employee_account (id),
    CONSTRAINT ck_attendance_clock_order CHECK (clock_out_at_utc IS NULL OR clock_out_at_utc > clock_in_at_utc),
    CONSTRAINT ck_attendance_autoclose CHECK (
        auto_closed_at_utc IS NULL OR
        (clock_out_at_utc IS NOT NULL AND auto_closed_at_utc = clock_out_at_utc)
    )
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- employee_id is retained here for a unique active-break key. The service must
-- verify it matches the employee_id of attendance_session_id on every write.
CREATE TABLE attendance_break (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    attendance_session_id BIGINT UNSIGNED NOT NULL,
    employee_id BIGINT UNSIGNED NOT NULL,
    started_at_utc DATETIME(6) NOT NULL,
    ended_at_utc DATETIME(6) NULL,
    start_source VARCHAR(40) NOT NULL,
    end_source VARCHAR(40) NULL,
    active_employee_id BIGINT UNSIGNED
        GENERATED ALWAYS AS (CASE WHEN ended_at_utc IS NULL THEN employee_id ELSE NULL END) STORED,
    created_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_break_attendance FOREIGN KEY (attendance_session_id) REFERENCES attendance_session (id),
    CONSTRAINT fk_break_employee FOREIGN KEY (employee_id) REFERENCES employee_account (id),
    CONSTRAINT uq_break_one_active_employee UNIQUE (active_employee_id),
    CONSTRAINT ck_break_time_order CHECK (ended_at_utc IS NULL OR ended_at_utc > started_at_utc)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE attendance_day_result (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    employee_id BIGINT UNSIGNED NOT NULL,
    workday DATE NOT NULL,
    attendance_session_id BIGINT UNSIGNED NULL,
    attendance_status VARCHAR(24) NOT NULL,
    pay_treatment VARCHAR(24) NULL,
    is_system_generated BOOLEAN NOT NULL DEFAULT FALSE,
    policy_version VARCHAR(80) NULL,
    evaluated_at_utc DATETIME(6) NULL,
    updated_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_attendance_result_employee_workday UNIQUE (employee_id, workday),
    CONSTRAINT fk_day_result_employee FOREIGN KEY (employee_id) REFERENCES employee_account (id),
    CONSTRAINT fk_day_result_session FOREIGN KEY (attendance_session_id) REFERENCES attendance_session (id),
    CONSTRAINT ck_day_result_status CHECK (
        attendance_status IN ('PRESENT', 'LATE', 'HALF_DAY', 'ABSENT', 'ON_LEAVE', 'HOLIDAY', 'WEEKLY_OFF', 'NEEDS_REVIEW')
    ),
    CONSTRAINT ck_day_result_pay CHECK (pay_treatment IS NULL OR pay_treatment IN ('PAID', 'UNPAID', 'LOP'))
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE attendance_explanation (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    attendance_day_result_id BIGINT UNSIGNED NOT NULL,
    employee_id BIGINT UNSIGNED NOT NULL,
    reason VARCHAR(1000) NOT NULL,
    supporting_note VARCHAR(4000) NULL,
    decision VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    reviewer_id BIGINT UNSIGNED NULL,
    reviewed_at_utc DATETIME(6) NULL,
    reviewer_reason VARCHAR(1000) NULL,
    created_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_explanation_result FOREIGN KEY (attendance_day_result_id) REFERENCES attendance_day_result (id),
    CONSTRAINT fk_explanation_employee FOREIGN KEY (employee_id) REFERENCES employee_account (id),
    CONSTRAINT fk_explanation_reviewer FOREIGN KEY (reviewer_id) REFERENCES employee_account (id),
    CONSTRAINT ck_explanation_decision CHECK (decision IN ('PENDING', 'ACCEPTED', 'REJECTED'))
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE task (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    title VARCHAR(240) NOT NULL,
    description TEXT NULL,
    project_name VARCHAR(160) NULL,
    priority VARCHAR(16) NOT NULL,
    recurrence VARCHAR(20) NOT NULL DEFAULT 'NONE',
    starts_on DATE NULL,
    due_on DATE NULL,
    is_archived BOOLEAN NOT NULL DEFAULT FALSE,
    created_by BIGINT UNSIGNED NOT NULL,
    created_at_utc DATETIME(6) NOT NULL,
    updated_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_task_creator FOREIGN KEY (created_by) REFERENCES employee_account (id),
    CONSTRAINT ck_task_priority CHECK (priority IN ('LOW', 'MEDIUM', 'HIGH', 'URGENT')),
    CONSTRAINT ck_task_recurrence CHECK (recurrence IN ('NONE', 'DAILY', 'WEEKLY')),
    CONSTRAINT ck_task_dates CHECK (due_on IS NULL OR starts_on IS NULL OR due_on >= starts_on)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE task_assignment (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    task_id BIGINT UNSIGNED NOT NULL,
    employee_id BIGINT UNSIGNED NOT NULL,
    task_title_snapshot VARCHAR(240) NOT NULL,
    scheduled_for DATE NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'TODO',
    assigned_by BIGINT UNSIGNED NOT NULL,
    assigned_at_utc DATETIME(6) NOT NULL,
    updated_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_task_assignment_task FOREIGN KEY (task_id) REFERENCES task (id),
    CONSTRAINT fk_task_assignment_employee FOREIGN KEY (employee_id) REFERENCES employee_account (id),
    CONSTRAINT fk_task_assignment_actor FOREIGN KEY (assigned_by) REFERENCES employee_account (id),
    CONSTRAINT ck_task_assignment_status CHECK (
        status IN ('TODO', 'IN_PROGRESS', 'ON_HOLD', 'DONE', 'CANCELLED', 'BLOCKED')
    ),
    CONSTRAINT uq_task_employee_schedule UNIQUE (task_id, employee_id, scheduled_for)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE task_comment (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    task_assignment_id BIGINT UNSIGNED NOT NULL,
    employee_id BIGINT UNSIGNED NOT NULL,
    comment_text VARCHAR(4000) NOT NULL,
    created_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_task_comment_assignment FOREIGN KEY (task_assignment_id) REFERENCES task_assignment (id),
    CONSTRAINT fk_task_comment_employee FOREIGN KEY (employee_id) REFERENCES employee_account (id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- A timer row represents one uninterrupted work interval. Breaks and manual
-- pauses end the interval; resuming creates a new interval after an explicit action.
CREATE TABLE task_timer (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    task_assignment_id BIGINT UNSIGNED NOT NULL,
    employee_id BIGINT UNSIGNED NOT NULL,
    attendance_session_id BIGINT UNSIGNED NOT NULL,
    started_at_utc DATETIME(6) NOT NULL,
    ended_at_utc DATETIME(6) NULL,
    end_reason VARCHAR(24) NULL,
    active_employee_id BIGINT UNSIGNED
        GENERATED ALWAYS AS (CASE WHEN ended_at_utc IS NULL THEN employee_id ELSE NULL END) STORED,
    created_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_task_timer_assignment FOREIGN KEY (task_assignment_id) REFERENCES task_assignment (id),
    CONSTRAINT fk_task_timer_employee FOREIGN KEY (employee_id) REFERENCES employee_account (id),
    CONSTRAINT fk_task_timer_attendance FOREIGN KEY (attendance_session_id) REFERENCES attendance_session (id),
    CONSTRAINT uq_task_timer_one_active_employee UNIQUE (active_employee_id),
    CONSTRAINT ck_task_timer_time_order CHECK (ended_at_utc IS NULL OR ended_at_utc > started_at_utc),
    CONSTRAINT ck_task_timer_end_reason CHECK (
        (ended_at_utc IS NULL AND end_reason IS NULL) OR
        (ended_at_utc IS NOT NULL AND end_reason IS NOT NULL AND
         end_reason IN ('MANUAL', 'BREAK', 'CLOCK_OUT', 'AUTO_CLOSE'))
    )
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE leave_type (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    name VARCHAR(100) NOT NULL,
    pay_treatment VARCHAR(16) NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_by BIGINT UNSIGNED NOT NULL,
    created_at_utc DATETIME(6) NOT NULL,
    updated_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_leave_type_name UNIQUE (name),
    CONSTRAINT fk_leave_type_actor FOREIGN KEY (created_by) REFERENCES employee_account (id),
    CONSTRAINT ck_leave_type_pay CHECK (pay_treatment IN ('PAID', 'UNPAID'))
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE scheduled_leave (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    employee_id BIGINT UNSIGNED NOT NULL,
    leave_type_id BIGINT UNSIGNED NOT NULL,
    starts_on DATE NOT NULL,
    ends_on DATE NOT NULL,
    reason VARCHAR(1000) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'SCHEDULED',
    created_by BIGINT UNSIGNED NOT NULL,
    cancelled_by BIGINT UNSIGNED NULL,
    cancelled_at_utc DATETIME(6) NULL,
    cancellation_reason VARCHAR(1000) NULL,
    created_at_utc DATETIME(6) NOT NULL,
    updated_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_scheduled_leave_employee FOREIGN KEY (employee_id) REFERENCES employee_account (id),
    CONSTRAINT fk_scheduled_leave_type FOREIGN KEY (leave_type_id) REFERENCES leave_type (id),
    CONSTRAINT fk_scheduled_leave_creator FOREIGN KEY (created_by) REFERENCES employee_account (id),
    CONSTRAINT fk_scheduled_leave_canceller FOREIGN KEY (cancelled_by) REFERENCES employee_account (id),
    CONSTRAINT ck_scheduled_leave_dates CHECK (ends_on >= starts_on),
    CONSTRAINT ck_scheduled_leave_status CHECK (status IN ('SCHEDULED', 'CANCELLED'))
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE leave_rule (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    leave_type_id BIGINT UNSIGNED NOT NULL,
    period_type VARCHAR(16) NOT NULL,
    limit_days DECIMAL(6,2) NOT NULL,
    applies_to_all_employees BOOLEAN NOT NULL DEFAULT FALSE,
    employee_id BIGINT UNSIGNED NULL,
    group_id BIGINT UNSIGNED NULL,
    effective_from DATE NOT NULL,
    effective_to DATE NULL,
    absence_consumes_allowance BOOLEAN NOT NULL DEFAULT FALSE,
    created_by BIGINT UNSIGNED NOT NULL,
    created_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_leave_rule_type FOREIGN KEY (leave_type_id) REFERENCES leave_type (id),
    CONSTRAINT fk_leave_rule_employee FOREIGN KEY (employee_id) REFERENCES employee_account (id),
    CONSTRAINT fk_leave_rule_group FOREIGN KEY (group_id) REFERENCES employee_group (id),
    CONSTRAINT fk_leave_rule_actor FOREIGN KEY (created_by) REFERENCES employee_account (id),
    CONSTRAINT ck_leave_rule_period CHECK (period_type IN ('WEEK', 'MONTH', 'YEAR')),
    CONSTRAINT ck_leave_rule_limit CHECK (limit_days > 0),
    CONSTRAINT ck_leave_rule_target CHECK (
        (applies_to_all_employees = TRUE AND employee_id IS NULL AND group_id IS NULL) OR
        (applies_to_all_employees = FALSE AND employee_id IS NOT NULL AND group_id IS NULL) OR
        (applies_to_all_employees = FALSE AND employee_id IS NULL AND group_id IS NOT NULL)
    ),
    CONSTRAINT ck_leave_rule_dates CHECK (effective_to IS NULL OR effective_to >= effective_from)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE business_policy_version (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    policy_name VARCHAR(100) NOT NULL,
    version_label VARCHAR(80) NOT NULL,
    effective_from DATE NOT NULL,
    effective_to DATE NULL,
    timezone_id VARCHAR(64) NOT NULL,
    policy_values JSON NOT NULL,
    created_by BIGINT UNSIGNED NOT NULL,
    created_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_policy_name_version UNIQUE (policy_name, version_label),
    CONSTRAINT fk_policy_actor FOREIGN KEY (created_by) REFERENCES employee_account (id),
    CONSTRAINT ck_policy_dates CHECK (effective_to IS NULL OR effective_to >= effective_from)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE attendance_correction (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    attendance_session_id BIGINT UNSIGNED NULL,
    attendance_day_result_id BIGINT UNSIGNED NULL,
    corrected_by BIGINT UNSIGNED NOT NULL,
    correction_reason VARCHAR(1000) NOT NULL,
    before_values JSON NOT NULL,
    after_values JSON NOT NULL,
    corrected_at_utc DATETIME(6) NOT NULL,
    request_correlation_id VARCHAR(100) NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_correction_session FOREIGN KEY (attendance_session_id) REFERENCES attendance_session (id),
    CONSTRAINT fk_correction_result FOREIGN KEY (attendance_day_result_id) REFERENCES attendance_day_result (id),
    CONSTRAINT fk_correction_actor FOREIGN KEY (corrected_by) REFERENCES employee_account (id),
    CONSTRAINT ck_correction_target CHECK (
        attendance_session_id IS NOT NULL OR attendance_day_result_id IS NOT NULL
    )
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE audit_log (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    actor_id BIGINT UNSIGNED NULL,
    action VARCHAR(100) NOT NULL,
    entity_type VARCHAR(80) NOT NULL,
    entity_id VARCHAR(100) NOT NULL,
    occurred_at_utc DATETIME(6) NOT NULL,
    before_values JSON NULL,
    after_values JSON NULL,
    reason VARCHAR(1000) NULL,
    request_correlation_id VARCHAR(100) NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_audit_actor FOREIGN KEY (actor_id) REFERENCES employee_account (id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Authentication event history is separate from business audit history.
-- Never store passwords, password hashes, tokens, or secrets in this table.
CREATE TABLE auth_event (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    employee_id BIGINT UNSIGNED NULL,
    attempted_login_id VARCHAR(100) NULL,
    event_type VARCHAR(32) NOT NULL,
    occurred_at_utc DATETIME(6) NOT NULL,
    source_ip VARCHAR(45) NULL,
    user_agent VARCHAR(500) NULL,
    safe_metadata JSON NULL,
    PRIMARY KEY (id),
    CONSTRAINT fk_auth_event_employee FOREIGN KEY (employee_id) REFERENCES employee_account (id),
    CONSTRAINT ck_auth_event_type CHECK (
        event_type IN (
            'LOGIN_SUCCESS', 'LOGIN_FAILURE', 'LOGOUT', 'SESSION_EXPIRED',
            'ACCOUNT_LOCKED', 'PASSWORD_CHANGED', 'PASSWORD_RESET'
        )
    )
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE notification (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    employee_id BIGINT UNSIGNED NOT NULL,
    category VARCHAR(40) NOT NULL,
    title VARCHAR(200) NOT NULL,
    message VARCHAR(2000) NOT NULL,
    idempotency_key VARCHAR(160) NOT NULL,
    created_at_utc DATETIME(6) NOT NULL,
    read_at_utc DATETIME(6) NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_notification_employee_idempotency UNIQUE (employee_id, idempotency_key),
    CONSTRAINT fk_notification_employee FOREIGN KEY (employee_id) REFERENCES employee_account (id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE email_delivery_log (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    recipient VARCHAR(254) NOT NULL,
    category VARCHAR(40) NOT NULL,
    idempotency_key VARCHAR(160) NOT NULL,
    attempted_at_utc DATETIME(6) NOT NULL,
    delivery_status VARCHAR(16) NOT NULL,
    safe_error_code VARCHAR(100) NULL,
    safe_error_message VARCHAR(500) NULL,
    attempt_number INT UNSIGNED NOT NULL DEFAULT 1,
    PRIMARY KEY (id),
    CONSTRAINT uq_email_delivery_idempotency_attempt UNIQUE (idempotency_key, attempt_number),
    CONSTRAINT ck_email_delivery_status CHECK (delivery_status IN ('QUEUED', 'SENT', 'FAILED'))
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE end_of_day_note (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    employee_id BIGINT UNSIGNED NOT NULL,
    workday DATE NOT NULL,
    note VARCHAR(2000) NOT NULL,
    submitted_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_end_of_day_note_employee_workday UNIQUE (employee_id, workday),
    CONSTRAINT fk_end_of_day_note_employee FOREIGN KEY (employee_id) REFERENCES employee_account (id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE daily_report_run (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    report_date DATE NOT NULL,
    report_type VARCHAR(24) NOT NULL,
    policy_version VARCHAR(80) NULL,
    generation_status VARCHAR(16) NOT NULL,
    generated_at_utc DATETIME(6) NULL,
    created_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_daily_report_date_type UNIQUE (report_date, report_type),
    CONSTRAINT ck_daily_report_type CHECK (report_type IN ('DAILY', 'WEEKLY', 'MONTHLY')),
    CONSTRAINT ck_daily_report_status CHECK (generation_status IN ('PENDING', 'GENERATED', 'FAILED'))
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE report_recipient (
    id BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
    report_type VARCHAR(24) NOT NULL,
    email_address VARCHAR(254) NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_by BIGINT UNSIGNED NOT NULL,
    created_at_utc DATETIME(6) NOT NULL,
    updated_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_report_recipient_type_email UNIQUE (report_type, email_address),
    CONSTRAINT fk_report_recipient_actor FOREIGN KEY (created_by) REFERENCES employee_account (id),
    CONSTRAINT ck_report_recipient_type CHECK (report_type IN ('DAILY', 'WEEKLY', 'MONTHLY'))
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- Store non-secret application settings only. Credentials and provider tokens
-- must be supplied through the deployment environment, never this table.
CREATE TABLE application_setting (
    setting_key VARCHAR(120) NOT NULL,
    setting_value JSON NOT NULL,
    updated_by BIGINT UNSIGNED NOT NULL,
    updated_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (setting_key),
    CONSTRAINT fk_application_setting_actor FOREIGN KEY (updated_by) REFERENCES employee_account (id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
