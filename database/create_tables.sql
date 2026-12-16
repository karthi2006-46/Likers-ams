-- LIKERS AMS - consolidated target schema (MySQL 8.0.16+, InnoDB, utf8mb4).
-- Generated from the real live schema dump plus every additive script in
-- docs-internal/db-changes. Review in MySQL Workbench before running.
-- Creates tables only. No database, seed data, migration or destructive statement.
-- flyway_schema_history is intentionally excluded: it is a leftover baseline table
-- the project does not use (see RELEASE_READINESS_REPORT.md).
-- Apply to an empty database after approval, then run database/indexes.sql only if
-- the indexes are not already present in this file.

SET FOREIGN_KEY_CHECKS = 0;

CREATE TABLE `attendance_break` (
  `attendance_session_id` bigint NOT NULL,
  `created_at_utc` datetime(6) NOT NULL,
  `employee_id` bigint NOT NULL,
  `ended_at_utc` datetime(6) DEFAULT NULL,
  `id` bigint NOT NULL AUTO_INCREMENT,
  `started_at_utc` datetime(6) NOT NULL,
  `end_source` varchar(40) DEFAULT NULL,
  `start_source` varchar(40) NOT NULL,
  `active_employee_id` bigint DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_break_one_active_employee` (`active_employee_id`),
  KEY `FKrodlf1lae4urfhqodgpfhp87f` (`attendance_session_id`),
  KEY `FKkolyohucsbryptwdnlie4g4ys` (`employee_id`),
  CONSTRAINT `FKkolyohucsbryptwdnlie4g4ys` FOREIGN KEY (`employee_id`) REFERENCES `employee_account` (`id`),
  CONSTRAINT `FKrodlf1lae4urfhqodgpfhp87f` FOREIGN KEY (`attendance_session_id`) REFERENCES `attendance_session` (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=8 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `attendance_correction` (
  `attendance_session_id` bigint DEFAULT NULL,
  `corrected_at_utc` datetime(6) NOT NULL,
  `corrected_by` bigint NOT NULL,
  `id` bigint NOT NULL AUTO_INCREMENT,
  `request_correlation_id` varchar(100) DEFAULT NULL,
  `correction_reason` varchar(1000) NOT NULL,
  `after_values` json NOT NULL,
  `before_values` json NOT NULL,
  PRIMARY KEY (`id`),
  KEY `FK74nj14qkwghasu30juh6grfxf` (`attendance_session_id`),
  KEY `FKkx56kqsg50oar47s5vrvo0tac` (`corrected_by`),
  CONSTRAINT `FK74nj14qkwghasu30juh6grfxf` FOREIGN KEY (`attendance_session_id`) REFERENCES `attendance_session` (`id`),
  CONSTRAINT `FKkx56kqsg50oar47s5vrvo0tac` FOREIGN KEY (`corrected_by`) REFERENCES `employee_account` (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=2 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `attendance_day_result` (
  `is_system_generated` bit(1) NOT NULL,
  `workday` date NOT NULL,
  `attendance_session_id` bigint DEFAULT NULL,
  `employee_id` bigint NOT NULL,
  `evaluated_at_utc` datetime(6) DEFAULT NULL,
  `id` bigint NOT NULL AUTO_INCREMENT,
  `updated_at_utc` datetime(6) NOT NULL,
  `policy_version` varchar(80) DEFAULT NULL,
  `attendance_status` enum('ABSENT','HALF_DAY','HOLIDAY','LATE','NEEDS_REVIEW','ON_LEAVE','PRESENT','WEEKLY_OFF') NOT NULL,
  `pay_treatment` enum('LOP','PAID','UNPAID') DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_attendance_result_employee_workday` (`employee_id`,`workday`),
  KEY `FKga0ree68mhhtf6sxs8wvm4uiv` (`attendance_session_id`),
  KEY `FKrk35er4xtv0xkslg8i4e8vjn0` (`employee_id`),
  CONSTRAINT `FKga0ree68mhhtf6sxs8wvm4uiv` FOREIGN KEY (`attendance_session_id`) REFERENCES `attendance_session` (`id`),
  CONSTRAINT `FKrk35er4xtv0xkslg8i4e8vjn0` FOREIGN KEY (`employee_id`) REFERENCES `employee_account` (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=2 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `attendance_explanation` (
  `attendance_day_result_id` bigint NOT NULL,
  `created_at_utc` datetime(6) NOT NULL,
  `employee_id` bigint NOT NULL,
  `id` bigint NOT NULL AUTO_INCREMENT,
  `reviewed_at_utc` datetime(6) DEFAULT NULL,
  `reviewer_id` bigint DEFAULT NULL,
  `reason` varchar(1000) NOT NULL,
  `reviewer_reason` varchar(1000) DEFAULT NULL,
  `supporting_note` varchar(4000) DEFAULT NULL,
  `decision` enum('ACCEPTED','PENDING','REJECTED') NOT NULL,
  PRIMARY KEY (`id`),
  KEY `FKe50a5sokmuuu444jegkyjku3c` (`attendance_day_result_id`),
  KEY `FK6su3yvsw4txrgx8ausf8lcvxg` (`employee_id`),
  KEY `FKkikvqtrhv5ihsvj697yo02rx8` (`reviewer_id`),
  CONSTRAINT `FK6su3yvsw4txrgx8ausf8lcvxg` FOREIGN KEY (`employee_id`) REFERENCES `employee_account` (`id`),
  CONSTRAINT `FKe50a5sokmuuu444jegkyjku3c` FOREIGN KEY (`attendance_day_result_id`) REFERENCES `attendance_day_result` (`id`),
  CONSTRAINT `FKkikvqtrhv5ihsvj697yo02rx8` FOREIGN KEY (`reviewer_id`) REFERENCES `employee_account` (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=2 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `attendance_session` (
  `needs_review` bit(1) NOT NULL,
  `workday` date NOT NULL,
  `auto_closed_at_utc` datetime(6) DEFAULT NULL,
  `clock_in_at_utc` datetime(6) NOT NULL,
  `clock_out_at_utc` datetime(6) DEFAULT NULL,
  `created_at_utc` datetime(6) NOT NULL,
  `employee_id` bigint NOT NULL,
  `id` bigint NOT NULL AUTO_INCREMENT,
  `updated_at_utc` datetime(6) NOT NULL,
  `clock_in_source` varchar(40) NOT NULL,
  `clock_out_source` varchar(40) DEFAULT NULL,
  `timezone_id` varchar(64) NOT NULL,
  `auto_close_policy_version` varchar(80) DEFAULT NULL,
  `review_reason` varchar(500) DEFAULT NULL,
  `attendance_day_status` varchar(20) DEFAULT NULL,
  `corrected_at_utc` datetime(6) DEFAULT NULL,
  `correction_reason` varchar(1000) DEFAULT NULL,
  `was_late` bit(1) NOT NULL,
  `open_employee_id` bigint DEFAULT NULL,
  UNIQUE KEY `uq_attendance_one_open_employee` (`open_employee_id`),
  KEY `idx_attendance_open_employee` (`employee_id`,`clock_out_at_utc`,`workday`),
  PRIMARY KEY (`id`),
  CONSTRAINT `FK58g1yvfsn7w8vcepfwejmcn87` FOREIGN KEY (`employee_id`) REFERENCES `employee_account` (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=9 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `audit_log` (
  `actor_id` bigint DEFAULT NULL,
  `id` bigint NOT NULL AUTO_INCREMENT,
  `occurred_at_utc` datetime(6) NOT NULL,
  `entity_type` varchar(80) NOT NULL,
  `action` varchar(100) NOT NULL,
  `entity_id` varchar(100) NOT NULL,
  `request_correlation_id` varchar(100) DEFAULT NULL,
  `reason` varchar(1000) DEFAULT NULL,
  `after_values` json DEFAULT NULL,
  `before_values` json DEFAULT NULL,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=70 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `auth_event` (
  `employee_id` bigint DEFAULT NULL,
  `id` bigint NOT NULL AUTO_INCREMENT,
  `occurred_at_utc` datetime(6) NOT NULL,
  `attempted_login_id` varchar(100) DEFAULT NULL,
  `event_type` enum('ACCOUNT_LOCKED','LOGIN_FAILURE','LOGIN_SUCCESS','LOGOUT','PASSWORD_CHANGED','SESSION_EXPIRED') NOT NULL,
  PRIMARY KEY (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=182 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `employee_account` (
  `failed_login_count` int NOT NULL,
  `is_active` bit(1) NOT NULL,
  `must_change_password` bit(1) NOT NULL,
  `created_at_utc` datetime(6) NOT NULL,
  `id` bigint NOT NULL AUTO_INCREMENT,
  `locked_until_utc` datetime(6) DEFAULT NULL,
  `updated_at_utc` datetime(6) NOT NULL,
  `employee_code` varchar(50) NOT NULL,
  `department` varchar(100) DEFAULT NULL,
  `designation` varchar(100) DEFAULT NULL,
  `first_name` varchar(100) NOT NULL,
  `last_name` varchar(100) NOT NULL,
  `login_id` varchar(100) NOT NULL,
  `email` varchar(254) NOT NULL,
  `password_hash` varchar(255) NOT NULL,
  `role` enum('ADMIN','EMPLOYEE') NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UK5739awxik4skpagjljx7rke0c` (`employee_code`),
  UNIQUE KEY `UKgo59r9lfmlww7vlr2ng4qi3oa` (`login_id`),
  UNIQUE KEY `UK2n2x7jqdgwn2081mkag0841k6` (`email`)
) ENGINE=InnoDB AUTO_INCREMENT=4 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `holiday` (
  `applies_globally` bit(1) NOT NULL,
  `holiday_date` date NOT NULL,
  `is_active` bit(1) NOT NULL,
  `created_at_utc` datetime(6) NOT NULL,
  `created_by` bigint NOT NULL,
  `id` bigint NOT NULL AUTO_INCREMENT,
  `updated_at_utc` datetime(6) NOT NULL,
  `holiday_type` varchar(40) NOT NULL,
  `name` varchar(160) NOT NULL,
  PRIMARY KEY (`id`),
  KEY `FK60fjryclo1di8tbypxaec8hsu` (`created_by`),
  CONSTRAINT `FK60fjryclo1di8tbypxaec8hsu` FOREIGN KEY (`created_by`) REFERENCES `employee_account` (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=2 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `holiday_scope` (
  `employee_id` bigint DEFAULT NULL,
  `holiday_id` bigint NOT NULL,
  `id` bigint NOT NULL AUTO_INCREMENT,
  PRIMARY KEY (`id`),
  KEY `FKnxkoobed1nh0r9w1vaajnps6y` (`employee_id`),
  KEY `FKf39ki6dni5gu1jgs5gdj65k8m` (`holiday_id`),
  CONSTRAINT `FKf39ki6dni5gu1jgs5gdj65k8m` FOREIGN KEY (`holiday_id`) REFERENCES `holiday` (`id`),
  CONSTRAINT `FKnxkoobed1nh0r9w1vaajnps6y` FOREIGN KEY (`employee_id`) REFERENCES `employee_account` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `leave_type` (
  `is_active` bit(1) NOT NULL,
  `created_at_utc` datetime(6) NOT NULL,
  `created_by` bigint NOT NULL,
  `id` bigint NOT NULL AUTO_INCREMENT,
  `updated_at_utc` datetime(6) NOT NULL,
  `name` varchar(100) NOT NULL,
  `pay_treatment` enum('PAID','UNPAID') NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UKdxx8ej97lrqn1votgtttfw9b9` (`name`),
  KEY `FK4xlwwscptgm7rbby57le4mmo1` (`created_by`),
  CONSTRAINT `FK4xlwwscptgm7rbby57le4mmo1` FOREIGN KEY (`created_by`) REFERENCES `employee_account` (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=2 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `notification` (
  `created_at_utc` datetime(6) NOT NULL,
  `employee_id` bigint NOT NULL,
  `id` bigint NOT NULL AUTO_INCREMENT,
  `read_at_utc` datetime(6) DEFAULT NULL,
  `category` varchar(40) NOT NULL,
  `idempotency_key` varchar(160) NOT NULL,
  `title` varchar(200) NOT NULL,
  `message` varchar(2000) NOT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_notification_employee_idempotency` (`employee_id`,`idempotency_key`),
  CONSTRAINT `FK54ubpjmfhgasityy1vwrx7hkq` FOREIGN KEY (`employee_id`) REFERENCES `employee_account` (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=7 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `schedule` (
  `allowed_end_time` time(6) DEFAULT NULL,
  `allowed_start_time` time(6) DEFAULT NULL,
  `fixed_end_time` time(6) DEFAULT NULL,
  `fixed_start_time` time(6) DEFAULT NULL,
  `grace_period_minutes` int DEFAULT NULL,
  `is_active` bit(1) NOT NULL,
  `required_minutes` int DEFAULT NULL,
  `created_at_utc` datetime(6) NOT NULL,
  `id` bigint NOT NULL AUTO_INCREMENT,
  `updated_at_utc` datetime(6) NOT NULL,
  `name` varchar(120) NOT NULL,
  `schedule_type` enum('FIXED','FLEXIBLE_DAILY','FLEXIBLE_WEEKLY') NOT NULL,
  `break_allowance_minutes` int DEFAULT 60,
  PRIMARY KEY (`id`),
  UNIQUE KEY `UKbs5r9n70832hqbegm4c0tpqos` (`name`)
) ENGINE=InnoDB AUTO_INCREMENT=3 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `schedule_assignment` (
  `effective_from` date NOT NULL,
  `effective_to` date DEFAULT NULL,
  `created_at_utc` datetime(6) NOT NULL,
  `created_by` bigint NOT NULL,
  `employee_id` bigint DEFAULT NULL,
  `id` bigint NOT NULL AUTO_INCREMENT,
  `schedule_id` bigint NOT NULL,
  PRIMARY KEY (`id`),
  KEY `FK73428rwh5mi9shx5nff4n2ngd` (`created_by`),
  KEY `FKg1rqt31do5iiifn1pdb1cra27` (`employee_id`),
  KEY `FKl85y024xnjrfq82kivrb7wxav` (`schedule_id`),
  CONSTRAINT `FK73428rwh5mi9shx5nff4n2ngd` FOREIGN KEY (`created_by`) REFERENCES `employee_account` (`id`),
  CONSTRAINT `FKg1rqt31do5iiifn1pdb1cra27` FOREIGN KEY (`employee_id`) REFERENCES `employee_account` (`id`),
  CONSTRAINT `FKl85y024xnjrfq82kivrb7wxav` FOREIGN KEY (`schedule_id`) REFERENCES `schedule` (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=3 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `schedule_working_day` (
  `day_of_week` int NOT NULL,
  `schedule_id` bigint NOT NULL,
  PRIMARY KEY (`day_of_week`,`schedule_id`),
  KEY `FK61twnqnymsbngi7jbmiv9msq8` (`schedule_id`),
  CONSTRAINT `FK61twnqnymsbngi7jbmiv9msq8` FOREIGN KEY (`schedule_id`) REFERENCES `schedule` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `scheduled_leave` (
  `ends_on` date NOT NULL,
  `starts_on` date NOT NULL,
  `cancelled_at_utc` datetime(6) DEFAULT NULL,
  `cancelled_by` bigint DEFAULT NULL,
  `created_at_utc` datetime(6) NOT NULL,
  `created_by` bigint NOT NULL,
  `employee_id` bigint NOT NULL,
  `id` bigint NOT NULL AUTO_INCREMENT,
  `leave_type_id` bigint NOT NULL,
  `updated_at_utc` datetime(6) NOT NULL,
  `cancellation_reason` varchar(1000) DEFAULT NULL,
  `reason` varchar(1000) NOT NULL,
  `status` enum('CANCELLED','SCHEDULED') NOT NULL,
  PRIMARY KEY (`id`),
  KEY `FKiy2fea1e3pdt0aovtt7xfpqq` (`cancelled_by`),
  KEY `FK8nbob5fov8gg4o86qqjx40t0s` (`created_by`),
  KEY `FKcqdfy5uafsyds59ksfwn62fir` (`employee_id`),
  KEY `FK3gjvv886epdhrtrlq7r9ss4xt` (`leave_type_id`),
  CONSTRAINT `FK3gjvv886epdhrtrlq7r9ss4xt` FOREIGN KEY (`leave_type_id`) REFERENCES `leave_type` (`id`),
  CONSTRAINT `FK8nbob5fov8gg4o86qqjx40t0s` FOREIGN KEY (`created_by`) REFERENCES `employee_account` (`id`),
  CONSTRAINT `FKcqdfy5uafsyds59ksfwn62fir` FOREIGN KEY (`employee_id`) REFERENCES `employee_account` (`id`),
  CONSTRAINT `FKiy2fea1e3pdt0aovtt7xfpqq` FOREIGN KEY (`cancelled_by`) REFERENCES `employee_account` (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=2 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `task` (
  `due_on` date DEFAULT NULL,
  `is_archived` bit(1) NOT NULL,
  `starts_on` date DEFAULT NULL,
  `created_at_utc` datetime(6) NOT NULL,
  `created_by` bigint NOT NULL,
  `id` bigint NOT NULL AUTO_INCREMENT,
  `updated_at_utc` datetime(6) NOT NULL,
  `project_name` varchar(160) DEFAULT NULL,
  `title` varchar(240) NOT NULL,
  `description` text,
  `priority` enum('HIGH','LOW','MEDIUM','URGENT') NOT NULL,
  `recurrence` enum('DAILY','NONE','WEEKLY') NOT NULL,
  PRIMARY KEY (`id`),
  KEY `FKf4apdf28oo1lgr7b7riobfq43` (`created_by`),
  CONSTRAINT `FKf4apdf28oo1lgr7b7riobfq43` FOREIGN KEY (`created_by`) REFERENCES `employee_account` (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=3 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `task_assignment` (
  `scheduled_for` date NOT NULL,
  `assigned_at_utc` datetime(6) NOT NULL,
  `assigned_by` bigint NOT NULL,
  `employee_id` bigint NOT NULL,
  `id` bigint NOT NULL AUTO_INCREMENT,
  `task_id` bigint NOT NULL,
  `updated_at_utc` datetime(6) NOT NULL,
  `task_title_snapshot` varchar(240) NOT NULL,
  `status` enum('BLOCKED','CANCELLED','DONE','IN_PROGRESS','ON_HOLD','TODO') NOT NULL,
  `effective_due_on` date DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `FK31e2bfek659qorrcyqjbdpm5d` (`assigned_by`),
  KEY `FKbfqc20hsiifxjeuxsli863sl6` (`employee_id`),
  KEY `FKjec38nl7lfmlgdn036w0h3hbt` (`task_id`),
  CONSTRAINT `FK31e2bfek659qorrcyqjbdpm5d` FOREIGN KEY (`assigned_by`) REFERENCES `employee_account` (`id`),
  CONSTRAINT `FKbfqc20hsiifxjeuxsli863sl6` FOREIGN KEY (`employee_id`) REFERENCES `employee_account` (`id`),
  CONSTRAINT `FKjec38nl7lfmlgdn036w0h3hbt` FOREIGN KEY (`task_id`) REFERENCES `task` (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=3 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `task_comment` (
  `created_at_utc` datetime(6) NOT NULL,
  `employee_id` bigint NOT NULL,
  `id` bigint NOT NULL AUTO_INCREMENT,
  `task_assignment_id` bigint NOT NULL,
  `comment_text` varchar(4000) NOT NULL,
  PRIMARY KEY (`id`),
  KEY `FKjemftw96w9aqhy6kgnsuma5ui` (`employee_id`),
  KEY `FKll10aqi4o53pa0uxsk91wqmbc` (`task_assignment_id`),
  CONSTRAINT `FKjemftw96w9aqhy6kgnsuma5ui` FOREIGN KEY (`employee_id`) REFERENCES `employee_account` (`id`),
  CONSTRAINT `FKll10aqi4o53pa0uxsk91wqmbc` FOREIGN KEY (`task_assignment_id`) REFERENCES `task_assignment` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE `task_timer` (
  `attendance_session_id` bigint NOT NULL,
  `created_at_utc` datetime(6) NOT NULL,
  `employee_id` bigint NOT NULL,
  `ended_at_utc` datetime(6) DEFAULT NULL,
  `id` bigint NOT NULL AUTO_INCREMENT,
  `started_at_utc` datetime(6) NOT NULL,
  `task_assignment_id` bigint NOT NULL,
  `end_reason` enum('AUTO_CLOSE','BREAK','CLOCK_OUT','MANUAL') DEFAULT NULL,
  `active_employee_id` bigint DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uq_task_timer_one_active_employee` (`active_employee_id`),
  KEY `FK6ctsyhgg94kqkp9mqx2neihnk` (`attendance_session_id`),
  KEY `FKq44fg8b0dm8e6p9uios72v2a9` (`employee_id`),
  KEY `FKg41l6n0ajpwbao81pawcik3c7` (`task_assignment_id`),
  CONSTRAINT `FK6ctsyhgg94kqkp9mqx2neihnk` FOREIGN KEY (`attendance_session_id`) REFERENCES `attendance_session` (`id`),
  CONSTRAINT `FKg41l6n0ajpwbao81pawcik3c7` FOREIGN KEY (`task_assignment_id`) REFERENCES `task_assignment` (`id`),
  CONSTRAINT `FKq44fg8b0dm8e6p9uios72v2a9` FOREIGN KEY (`employee_id`) REFERENCES `employee_account` (`id`)
) ENGINE=InnoDB AUTO_INCREMENT=3 DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- From docs-internal/db-changes/06_business_settings.sql
CREATE TABLE IF NOT EXISTS application_setting (
    setting_key VARCHAR(120) NOT NULL,
    setting_value JSON NOT NULL,
    updated_by BIGINT NOT NULL,
    updated_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (setting_key),
    CONSTRAINT fk_application_setting_actor FOREIGN KEY (updated_by) REFERENCES employee_account (id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- From docs-internal/db-changes/06_business_settings.sql
CREATE TABLE IF NOT EXISTS business_policy_version (
    id BIGINT NOT NULL AUTO_INCREMENT,
    policy_name VARCHAR(100) NOT NULL,
    version_label VARCHAR(80) NOT NULL,
    effective_from DATE NOT NULL,
    effective_to DATE NULL,
    timezone_id VARCHAR(64) NOT NULL,
    policy_values JSON NOT NULL,
    created_by BIGINT NOT NULL,
    created_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    CONSTRAINT uq_policy_name_version UNIQUE (policy_name, version_label),
    CONSTRAINT fk_policy_actor FOREIGN KEY (created_by) REFERENCES employee_account (id),
    CONSTRAINT ck_policy_dates CHECK (effective_to IS NULL OR effective_to >= effective_from)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- From docs-internal/db-changes/08_attendance_correction_request.sql
CREATE TABLE IF NOT EXISTS attendance_correction_request (
    id BIGINT NOT NULL AUTO_INCREMENT,
    employee_id BIGINT NOT NULL,
    attendance_session_id BIGINT NOT NULL,
    correction_type VARCHAR(40) NOT NULL,
    status VARCHAR(20) NOT NULL,
    reason VARCHAR(1000) NOT NULL,
    requested_clock_in_at_utc DATETIME(6) NULL,
    requested_clock_out_at_utc DATETIME(6) NULL,
    requested_workday DATE NULL,
    break_id BIGINT NULL,
    requested_break_started_at_utc DATETIME(6) NULL,
    requested_break_ended_at_utc DATETIME(6) NULL,
    requested_at_utc DATETIME(6) NOT NULL,
    reviewed_by BIGINT NULL,
    reviewed_at_utc DATETIME(6) NULL,
    reviewer_reason VARCHAR(1000) NULL,
    updated_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    KEY idx_correction_request_employee_time (employee_id, requested_at_utc),
    KEY idx_correction_request_status (status, requested_at_utc),
    KEY idx_correction_request_session (attendance_session_id),
    CONSTRAINT fk_correction_request_employee FOREIGN KEY (employee_id) REFERENCES employee_account (id),
    CONSTRAINT fk_correction_request_session FOREIGN KEY (attendance_session_id) REFERENCES attendance_session (id),
    CONSTRAINT fk_correction_request_reviewer FOREIGN KEY (reviewed_by) REFERENCES employee_account (id),
    CONSTRAINT ck_correction_request_status CHECK (status IN ('PENDING','APPROVED','REJECTED','CANCELLED'))
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- From docs-internal/db-changes/09_notification_delivery_preferences.sql
CREATE TABLE IF NOT EXISTS notification_delivery (
    id BIGINT NOT NULL AUTO_INCREMENT,
    notification_id BIGINT NOT NULL,
    channel VARCHAR(20) NOT NULL,
    status VARCHAR(20) NOT NULL,
    attempts INT NOT NULL DEFAULT 0,
    last_error VARCHAR(500) NULL,
    sent_at_utc DATETIME(6) NULL,
    created_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_notification_delivery_channel (notification_id, channel),
    KEY idx_notification_delivery_status (channel, status, created_at_utc),
    CONSTRAINT fk_notification_delivery_notification FOREIGN KEY (notification_id) REFERENCES notification (id),
    CONSTRAINT ck_notification_delivery_channel CHECK (channel IN ('IN_APP','EMAIL')),
    CONSTRAINT ck_notification_delivery_status CHECK (status IN ('PENDING','SENT','FAILED'))
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- From docs-internal/db-changes/09_notification_delivery_preferences.sql
CREATE TABLE IF NOT EXISTS notification_preference (
    id BIGINT NOT NULL AUTO_INCREMENT,
    employee_id BIGINT NOT NULL,
    category VARCHAR(40) NOT NULL,
    channel VARCHAR(20) NOT NULL,
    enabled BIT(1) NOT NULL,
    updated_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_notification_preference (employee_id, category, channel),
    CONSTRAINT fk_notification_preference_employee FOREIGN KEY (employee_id) REFERENCES employee_account (id)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- From docs-internal/db-changes/11_task_extension_request.sql
CREATE TABLE IF NOT EXISTS task_extension_request (
    id BIGINT NOT NULL AUTO_INCREMENT,
    task_assignment_id BIGINT NOT NULL,
    employee_id BIGINT NOT NULL,
    requested_days INT NOT NULL,
    approved_days INT NULL,
    reason VARCHAR(1000) NOT NULL,
    status VARCHAR(20) NOT NULL,
    reviewed_by BIGINT NULL,
    reviewed_at_utc DATETIME(6) NULL,
    reviewer_reason VARCHAR(1000) NULL,
    requested_at_utc DATETIME(6) NOT NULL,
    updated_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    KEY idx_extension_assignment (task_assignment_id, status),
    KEY idx_extension_employee (employee_id, requested_at_utc),
    CONSTRAINT fk_extension_assignment FOREIGN KEY (task_assignment_id) REFERENCES task_assignment (id),
    CONSTRAINT fk_extension_employee FOREIGN KEY (employee_id) REFERENCES employee_account (id),
    CONSTRAINT fk_extension_reviewer FOREIGN KEY (reviewed_by) REFERENCES employee_account (id),
    CONSTRAINT ck_extension_status CHECK (status IN ('PENDING','APPROVED','REJECTED')),
    CONSTRAINT ck_extension_days CHECK (requested_days >= 1)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- From docs-internal/db-changes/12_work_report.sql
CREATE TABLE IF NOT EXISTS work_report (
    id BIGINT NOT NULL AUTO_INCREMENT,
    employee_id BIGINT NOT NULL,
    report_date DATE NOT NULL,
    summary VARCHAR(2000) NULL,
    blockers VARCHAR(2000) NULL,
    status VARCHAR(20) NOT NULL,
    submitted_at_utc DATETIME(6) NULL,
    created_at_utc DATETIME(6) NOT NULL,
    updated_at_utc DATETIME(6) NOT NULL,
    PRIMARY KEY (id),
    UNIQUE KEY uq_work_report_employee_date (employee_id, report_date),
    KEY idx_work_report_date (report_date, status),
    CONSTRAINT fk_work_report_employee FOREIGN KEY (employee_id) REFERENCES employee_account (id),
    CONSTRAINT ck_work_report_status CHECK (status IN ('DRAFT','SUBMITTED'))
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

-- From docs-internal/db-changes/12_work_report.sql
CREATE TABLE IF NOT EXISTS work_report_item (
    id BIGINT NOT NULL AUTO_INCREMENT,
    report_id BIGINT NOT NULL,
    task_description VARCHAR(1000) NOT NULL,
    project_name VARCHAR(160) NULL,
    minutes_spent INT NOT NULL,
    PRIMARY KEY (id),
    KEY idx_work_report_item_report (report_id),
    CONSTRAINT fk_work_report_item_report FOREIGN KEY (report_id)
        REFERENCES work_report (id) ON DELETE CASCADE,
    CONSTRAINT ck_work_report_item_minutes CHECK (minutes_spent BETWEEN 0 AND 1440)
) ENGINE=InnoDB DEFAULT CHARACTER SET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

SET FOREIGN_KEY_CHECKS = 1;

