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

/**
 * Employee-submitted attendance correction request (Policy 4.9). Original
 * session values are preserved in attendance_correction when a request is
 * approved; this row keeps the requested values and the review outcome.
 */
@Entity
@Table(name = "attendance_correction_request")
public class AttendanceCorrectionRequest {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "employee_id", nullable = false)
    private EmployeeAccount employee;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "attendance_session_id", nullable = false)
    private AttendanceSession attendanceSession;

    @Enumerated(EnumType.STRING)
    @Column(name = "correction_type", nullable = false, length = 40)
    private CorrectionRequestType correctionType;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private CorrectionRequestStatus status;

    @Column(name = "reason", nullable = false, length = 1000)
    private String reason;

    @Column(name = "requested_clock_in_at_utc")
    private LocalDateTime requestedClockInAtUtc;

    @Column(name = "requested_clock_out_at_utc")
    private LocalDateTime requestedClockOutAtUtc;

    @Column(name = "requested_workday")
    private LocalDate requestedWorkday;

    @Column(name = "break_id")
    private Long breakId;

    @Column(name = "requested_break_started_at_utc")
    private LocalDateTime requestedBreakStartedAtUtc;

    @Column(name = "requested_break_ended_at_utc")
    private LocalDateTime requestedBreakEndedAtUtc;

    @Column(name = "requested_at_utc", nullable = false)
    private LocalDateTime requestedAtUtc;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reviewed_by")
    private EmployeeAccount reviewedBy;

    @Column(name = "reviewed_at_utc")
    private LocalDateTime reviewedAtUtc;

    @Column(name = "reviewer_reason", length = 1000)
    private String reviewerReason;

    @Column(name = "updated_at_utc", nullable = false)
    private LocalDateTime updatedAtUtc;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public EmployeeAccount getEmployee() { return employee; }
    public void setEmployee(EmployeeAccount employee) { this.employee = employee; }
    public AttendanceSession getAttendanceSession() { return attendanceSession; }
    public void setAttendanceSession(AttendanceSession attendanceSession) { this.attendanceSession = attendanceSession; }
    public CorrectionRequestType getCorrectionType() { return correctionType; }
    public void setCorrectionType(CorrectionRequestType correctionType) { this.correctionType = correctionType; }
    public CorrectionRequestStatus getStatus() { return status; }
    public void setStatus(CorrectionRequestStatus status) { this.status = status; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public LocalDateTime getRequestedClockInAtUtc() { return requestedClockInAtUtc; }
    public void setRequestedClockInAtUtc(LocalDateTime value) { this.requestedClockInAtUtc = value; }
    public LocalDateTime getRequestedClockOutAtUtc() { return requestedClockOutAtUtc; }
    public void setRequestedClockOutAtUtc(LocalDateTime value) { this.requestedClockOutAtUtc = value; }
    public LocalDate getRequestedWorkday() { return requestedWorkday; }
    public void setRequestedWorkday(LocalDate requestedWorkday) { this.requestedWorkday = requestedWorkday; }
    public Long getBreakId() { return breakId; }
    public void setBreakId(Long breakId) { this.breakId = breakId; }
    public LocalDateTime getRequestedBreakStartedAtUtc() { return requestedBreakStartedAtUtc; }
    public void setRequestedBreakStartedAtUtc(LocalDateTime value) { this.requestedBreakStartedAtUtc = value; }
    public LocalDateTime getRequestedBreakEndedAtUtc() { return requestedBreakEndedAtUtc; }
    public void setRequestedBreakEndedAtUtc(LocalDateTime value) { this.requestedBreakEndedAtUtc = value; }
    public LocalDateTime getRequestedAtUtc() { return requestedAtUtc; }
    public void setRequestedAtUtc(LocalDateTime requestedAtUtc) { this.requestedAtUtc = requestedAtUtc; }
    public EmployeeAccount getReviewedBy() { return reviewedBy; }
    public void setReviewedBy(EmployeeAccount reviewedBy) { this.reviewedBy = reviewedBy; }
    public LocalDateTime getReviewedAtUtc() { return reviewedAtUtc; }
    public void setReviewedAtUtc(LocalDateTime reviewedAtUtc) { this.reviewedAtUtc = reviewedAtUtc; }
    public String getReviewerReason() { return reviewerReason; }
    public void setReviewerReason(String reviewerReason) { this.reviewerReason = reviewerReason; }
    public LocalDateTime getUpdatedAtUtc() { return updatedAtUtc; }
    public void setUpdatedAtUtc(LocalDateTime updatedAtUtc) { this.updatedAtUtc = updatedAtUtc; }
}
