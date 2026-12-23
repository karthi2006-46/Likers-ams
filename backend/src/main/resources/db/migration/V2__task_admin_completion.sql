-- V2: admin completion workflow for task assignments.
-- Additive only: no enum change, no drops, no data removal.
ALTER TABLE task_assignment
    ADD COLUMN completed_at_utc DATETIME(6) NULL,
    ADD COLUMN completed_by BIGINT NULL,
    ADD COLUMN admin_note VARCHAR(1000) NULL,
    ADD CONSTRAINT fk_task_assignment_completed_by
        FOREIGN KEY (completed_by) REFERENCES employee_account (id);

CREATE INDEX idx_task_assignment_completed
    ON task_assignment (completed_at_utc);

-- Existing DONE rows are already finished work: treat them as completed/History.
UPDATE task_assignment
SET completed_at_utc = updated_at_utc
WHERE status = 'DONE' AND completed_at_utc IS NULL;
