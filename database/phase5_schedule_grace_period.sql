-- Manual, one-time schema adjustment for a database created from the earlier
-- schedule draft. Do not execute automatically or against an unapproved database.
-- First inspect the selected database and confirm that schedule.grace_period_minutes
-- is absent; the fresh create_tables.sql already includes this column.

SELECT COUNT(*) AS grace_period_column_exists
FROM information_schema.columns
WHERE table_schema = DATABASE()
  AND table_name = 'schedule'
  AND column_name = 'grace_period_minutes';

-- Only when the query above returns 0, execute this statement manually:
ALTER TABLE schedule
    ADD COLUMN grace_period_minutes INT UNSIGNED NULL AFTER allowed_end_time;
