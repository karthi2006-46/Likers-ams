package com.likers.ams.attendance;

import com.likers.ams.auth.EmployeeAccount;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.Map;

@Entity
@Table(name = "attendance_correction")
public class AttendanceCorrection {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "attendance_session_id")
    private AttendanceSession attendanceSession;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "corrected_by", nullable = false)
    private EmployeeAccount correctedBy;

    @Column(name = "correction_reason", nullable = false, length = 1000)
    private String reason;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "before_values", nullable = false)
    private Map<String, Object> beforeValues;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "after_values", nullable = false)
    private Map<String, Object> afterValues;

    @Column(name = "corrected_at_utc", nullable = false)
    private LocalDateTime correctedAtUtc;

    @Column(name = "request_correlation_id", length = 100)
    private String requestCorrelationId;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public AttendanceSession getAttendanceSession() { return attendanceSession; }
    public void setAttendanceSession(AttendanceSession attendanceSession) { this.attendanceSession = attendanceSession; }
    public EmployeeAccount getCorrectedBy() { return correctedBy; }
    public void setCorrectedBy(EmployeeAccount correctedBy) { this.correctedBy = correctedBy; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public Map<String, Object> getBeforeValues() { return beforeValues; }
    public void setBeforeValues(Map<String, Object> beforeValues) { this.beforeValues = beforeValues; }
    public Map<String, Object> getAfterValues() { return afterValues; }
    public void setAfterValues(Map<String, Object> afterValues) { this.afterValues = afterValues; }
    public LocalDateTime getCorrectedAtUtc() { return correctedAtUtc; }
    public void setCorrectedAtUtc(LocalDateTime correctedAtUtc) { this.correctedAtUtc = correctedAtUtc; }
    public String getRequestCorrelationId() { return requestCorrelationId; }
    public void setRequestCorrelationId(String requestCorrelationId) { this.requestCorrelationId = requestCorrelationId; }
}
