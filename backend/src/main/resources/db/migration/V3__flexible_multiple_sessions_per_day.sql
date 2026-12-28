-- V3: allow multiple attendance sessions per workday for FLEXIBLE schedules.
-- FIXED one-session-per-workday and FLEXIBLE no-overlap rules are enforced in
-- AttendanceManagementService, not by a database unique key.
CREATE INDEX idx_attendance_employee_workday
  ON attendance_session (employee_id, workday);

ALTER TABLE attendance_session
  DROP INDEX uq_attendance_employee_workday;