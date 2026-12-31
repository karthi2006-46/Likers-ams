package com.likers.ams.workreport;

import jakarta.persistence.Column;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Verifies the WorkReportHistory entity agrees with V4 without touching any database. */
class WorkReportHistoryEntityV4Test {
    @Test
    void entityMatchesApprovedV4Migration() throws Exception {
        String sql;
        try (InputStream in = getClass().getClassLoader()
                .getResourceAsStream("db/migration/V4__work_report_history.sql")) {
            assertThat(in).isNotNull();
            sql = new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
        String compact = sql.replaceAll("\\s+", " ").toLowerCase();

        assertThat(WorkReportHistory.class.getAnnotation(Table.class).name())
                .isEqualTo("work_report_history");
        assertThat(compact).contains("create table work_report_history (")
                .contains("id bigint not null auto_increment")
                .contains("employee_id bigint not null")
                .contains("report_date date not null")
                .contains("summary varchar(4000) not null")
                .contains("items_json json not null")
                .contains("tomorrow_plan varchar(4000) null")
                .contains("attendance_json json null")
                .contains("sent_at_utc datetime(6) not null")
                .contains("created_at_utc datetime(6) not null")
                .contains("primary key (id)")
                .contains("key idx_work_report_history_employee_date (employee_id, report_date)")
                .contains("key idx_work_report_history_sent_at_utc (sent_at_utc)")
                .contains("constraint fk_work_report_history_employee foreign key (employee_id) references employee_account (id)")
                .contains("engine=innodb default charset=utf8mb4 collate=utf8mb4_0900_ai_ci")
                .doesNotContain("drop ", "alter ");

        assertColumn("id", "id", false, 255, Long.class, false);
        assertColumn("employeeId", "employee_id", false, 255, Long.class, false);
        assertColumn("reportDate", "report_date", false, 255, LocalDate.class, false);
        assertColumn("summary", "summary", false, 4000, String.class, false);
        assertColumn("itemsJson", "items_json", false, 255, java.util.List.class, true);
        assertColumn("tomorrowPlan", "tomorrow_plan", true, 4000, String.class, false);
        assertColumn("attendanceJson", "attendance_json", true, 255, Map.class, true);
        assertColumn("sentAtUtc", "sent_at_utc", false, 255, LocalDateTime.class, false);
        assertColumn("createdAtUtc", "created_at_utc", false, 255, LocalDateTime.class, false);
    }

    private void assertColumn(String fieldName, String name, boolean nullable, int length,
                              Class<?> type, boolean json) throws Exception {
        var field = WorkReportHistory.class.getDeclaredField(fieldName);
        assertThat(field.getType()).isEqualTo(type);
        Column column = field.getAnnotation(Column.class);
        assertThat(column).as("column annotation for " + name).isNotNull();
        assertThat(column.name()).isEqualTo(name);
        assertThat(column.nullable()).isEqualTo(nullable);
        assertThat(column.length()).isEqualTo(length);
        if (json) {
            assertThat(field.getAnnotation(JdbcTypeCode.class)).isNotNull();
            assertThat(field.getAnnotation(JdbcTypeCode.class).value()).isEqualTo(SqlTypes.JSON);
        }
        if ("id".equals(name)) {
            assertThat(field.getAnnotation(Id.class)).isNotNull();
        }
    }
}
