package com.likers.ams.attendance;

import com.likers.ams.auth.EmployeeAccount;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "attendance_day_result")
public class AttendanceDayResult {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "employee_id", nullable = false)
    private EmployeeAccount employee;

    @Column(name = "workday", nullable = false)
    private LocalDate workday;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "attendance_session_id")
    private AttendanceSession attendanceSession;

    @Enumerated(EnumType.STRING)
    @Column(name = "attendance_status", nullable = false, length = 24)
    private AttendanceDayStatus attendanceStatus;

    @Enumerated(EnumType.STRING)
    @Column(name = "pay_treatment", length = 24)
    private AttendancePayTreatment payTreatment;

    @Column(name = "is_system_generated", nullable = false)
    private boolean systemGenerated;

    @Column(name = "policy_version", length = 80)
    private String policyVersion;

    @Column(name = "evaluated_at_utc")
    private LocalDateTime evaluatedAtUtc;

    @Column(name = "updated_at_utc", nullable = false)
    private LocalDateTime updatedAtUtc;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public EmployeeAccount getEmployee() { return employee; }
    public void setEmployee(EmployeeAccount employee) { this.employee = employee; }
    public LocalDate getWorkday() { return workday; }
    public void setWorkday(LocalDate workday) { this.workday = workday; }
    public AttendanceSession getAttendanceSession() { return attendanceSession; }
    public void setAttendanceSession(AttendanceSession attendanceSession) { this.attendanceSession = attendanceSession; }
    public AttendanceDayStatus getAttendanceStatus() { return attendanceStatus; }
    public void setAttendanceStatus(AttendanceDayStatus attendanceStatus) { this.attendanceStatus = attendanceStatus; }
    public AttendancePayTreatment getPayTreatment() { return payTreatment; }
    public void setPayTreatment(AttendancePayTreatment payTreatment) { this.payTreatment = payTreatment; }
    public boolean isSystemGenerated() { return systemGenerated; }
    public void setSystemGenerated(boolean systemGenerated) { this.systemGenerated = systemGenerated; }
    public String getPolicyVersion() { return policyVersion; }
    public void setPolicyVersion(String policyVersion) { this.policyVersion = policyVersion; }
    public LocalDateTime getEvaluatedAtUtc() { return evaluatedAtUtc; }
    public void setEvaluatedAtUtc(LocalDateTime evaluatedAtUtc) { this.evaluatedAtUtc = evaluatedAtUtc; }
    public LocalDateTime getUpdatedAtUtc() { return updatedAtUtc; }
    public void setUpdatedAtUtc(LocalDateTime updatedAtUtc) { this.updatedAtUtc = updatedAtUtc; }
}
