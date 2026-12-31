package com.likers.ams.workreport;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

/**
 * Stored copy of a successfully sent email-only work report (V4).
 * Separate from the legacy work_report / work_report_item tables and entities.
 * JSON columns mirror the AuditLog mapping style.
 */
@Entity
@Table(name = "work_report_history")
public class WorkReportHistory {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @Column(name = "employee_id", nullable = false)
    private Long employeeId;

    @Column(name = "report_date", nullable = false)
    private LocalDate reportDate;

    @Column(name = "summary", nullable = false, length = 4000)
    private String summary;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "items_json", nullable = false)
    private List<Map<String, Object>> itemsJson;

    @Column(name = "tomorrow_plan", length = 4000)
    private String tomorrowPlan;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "attendance_json")
    private Map<String, Object> attendanceJson;

    @Column(name = "sent_at_utc", nullable = false)
    private LocalDateTime sentAtUtc;

    @Column(name = "created_at_utc", nullable = false)
    private LocalDateTime createdAtUtc;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public Long getEmployeeId() { return employeeId; }
    public void setEmployeeId(Long employeeId) { this.employeeId = employeeId; }
    public LocalDate getReportDate() { return reportDate; }
    public void setReportDate(LocalDate reportDate) { this.reportDate = reportDate; }
    public String getSummary() { return summary; }
    public void setSummary(String summary) { this.summary = summary; }
    public List<Map<String, Object>> getItemsJson() { return itemsJson; }
    public void setItemsJson(List<Map<String, Object>> itemsJson) { this.itemsJson = itemsJson; }
    public String getTomorrowPlan() { return tomorrowPlan; }
    public void setTomorrowPlan(String tomorrowPlan) { this.tomorrowPlan = tomorrowPlan; }
    public Map<String, Object> getAttendanceJson() { return attendanceJson; }
    public void setAttendanceJson(Map<String, Object> attendanceJson) { this.attendanceJson = attendanceJson; }
    public LocalDateTime getSentAtUtc() { return sentAtUtc; }
    public void setSentAtUtc(LocalDateTime sentAtUtc) { this.sentAtUtc = sentAtUtc; }
    public LocalDateTime getCreatedAtUtc() { return createdAtUtc; }
    public void setCreatedAtUtc(LocalDateTime createdAtUtc) { this.createdAtUtc = createdAtUtc; }
}
