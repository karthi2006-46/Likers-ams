CREATE TABLE work_report_history (
  id BIGINT NOT NULL AUTO_INCREMENT,
  employee_id BIGINT NOT NULL,
  report_date DATE NOT NULL,
  summary VARCHAR(4000) NOT NULL,
  items_json JSON NOT NULL,
  tomorrow_plan VARCHAR(4000) NULL,
  attendance_json JSON NULL,
  sent_at_utc DATETIME(6) NOT NULL,
  created_at_utc DATETIME(6) NOT NULL,
  PRIMARY KEY (id),
  KEY idx_work_report_history_employee_date (employee_id, report_date),
  KEY idx_work_report_history_sent_at_utc (sent_at_utc),
  CONSTRAINT fk_work_report_history_employee FOREIGN KEY (employee_id) REFERENCES employee_account (id)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
