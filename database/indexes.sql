-- LIKERS AMS - proposed secondary indexes for manual review only.
-- Apply once, after create_tables.sql, to the approved empty database.
-- Do not run until the schema and MySQL version are approved.

CREATE INDEX idx_group_member_employee_dates
    ON employee_group_member (employee_id, effective_from, effective_to);

CREATE INDEX idx_schedule_assignment_employee_dates
    ON schedule_assignment (employee_id, effective_from, effective_to);

CREATE INDEX idx_schedule_assignment_group_dates
    ON schedule_assignment (group_id, effective_from, effective_to);

CREATE INDEX idx_holiday_date_active
    ON holiday (holiday_date, is_active);

CREATE INDEX idx_holiday_scope_employee
    ON holiday_scope (employee_id, holiday_id);

CREATE INDEX idx_holiday_scope_group
    ON holiday_scope (group_id, holiday_id);

CREATE INDEX idx_attendance_workday
    ON attendance_session (workday, employee_id);

CREATE INDEX idx_attendance_open_employee
    ON attendance_session (employee_id, clock_out_at_utc, workday);

CREATE INDEX idx_break_session_start
    ON attendance_break (attendance_session_id, started_at_utc);

CREATE INDEX idx_day_result_workday_status
    ON attendance_day_result (workday, attendance_status, employee_id);

CREATE INDEX idx_explanation_employee_status
    ON attendance_explanation (employee_id, decision, created_at_utc);

CREATE INDEX idx_task_assignment_employee_date
    ON task_assignment (employee_id, scheduled_for, status);

CREATE INDEX idx_task_assignment_task
    ON task_assignment (task_id, employee_id);

CREATE INDEX idx_task_comment_assignment_created
    ON task_comment (task_assignment_id, created_at_utc);

CREATE INDEX idx_task_timer_employee_start
    ON task_timer (employee_id, started_at_utc);

CREATE INDEX idx_task_timer_attendance
    ON task_timer (attendance_session_id, started_at_utc);

CREATE INDEX idx_scheduled_leave_employee_dates
    ON scheduled_leave (employee_id, starts_on, ends_on, status);

CREATE INDEX idx_leave_rule_employee_dates
    ON leave_rule (employee_id, effective_from, effective_to);

CREATE INDEX idx_leave_rule_group_dates
    ON leave_rule (group_id, effective_from, effective_to);

CREATE INDEX idx_policy_effective
    ON business_policy_version (policy_name, effective_from, effective_to);

CREATE INDEX idx_correction_session_time
    ON attendance_correction (attendance_session_id, corrected_at_utc);

CREATE INDEX idx_correction_result_time
    ON attendance_correction (attendance_day_result_id, corrected_at_utc);

CREATE INDEX idx_audit_entity_time
    ON audit_log (entity_type, entity_id, occurred_at_utc);

CREATE INDEX idx_audit_actor_time
    ON audit_log (actor_id, occurred_at_utc);

CREATE INDEX idx_auth_event_employee_time
    ON auth_event (employee_id, occurred_at_utc);

CREATE INDEX idx_auth_event_type_time
    ON auth_event (event_type, occurred_at_utc);

CREATE INDEX idx_notification_employee_unread
    ON notification (employee_id, read_at_utc, created_at_utc);

CREATE INDEX idx_email_delivery_status_attempt
    ON email_delivery_log (delivery_status, attempted_at_utc);

CREATE INDEX idx_report_recipient_type_active
    ON report_recipient (report_type, is_active, email_address);
