-- Manual, one-time schema adjustment for attendance status persistence.
-- This column stores the final attendance day status: PRESENT, LATE, HALF_DAY, ABSENT
-- Execute after verifying it does not already exist.

SELECT COUNT(*) AS attendance_day_status_column_exists
FROM information_schema.columns
WHERE table_schema = DATABASE()
  AND table_name = 'attendance_session'
  AND column_name = 'attendance_day_status';

-- Only when the query above returns 0, execute this statement manually:
ALTER TABLE attendance_session
    ADD COLUMN attendance_day_status VARCHAR(20) NULL AFTER needs_review;