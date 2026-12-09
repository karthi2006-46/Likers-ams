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
import jakarta.persistence.UniqueConstraint;

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(
        name = "attendance_session",
        uniqueConstraints = @UniqueConstraint(
                name = "uq_attendance_employee_workday",
                columnNames = {"employee_id", "workday"}
        )
)
public class AttendanceSession {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "employee_id", nullable = false)
    private EmployeeAccount employee;

    @Column(name = "workday", nullable = false)
    private LocalDate workday;

    @Column(name = "clock_in_at_utc", nullable = false)
    private LocalDateTime clockInAtUtc;

    @Column(name = "clock_out_at_utc")
    private LocalDateTime clockOutAtUtc;

    @Column(name = "timezone_id", nullable = false, length = 64)
    private String timezoneId;

    @Column(name = "clock_in_source", nullable = false, length = 40)
    private String clockInSource;

    @Column(name = "clock_out_source", length = 40)
    private String clockOutSource;

    @Column(name = "auto_closed_at_utc")
    private LocalDateTime autoClosedAtUtc;

    @Column(name = "auto_close_policy_version", length = 80)
    private String autoClosePolicyVersion;

    @Column(name = "needs_review", nullable = false)
    private boolean needsReview;

    @Column(name = "review_reason", length = 500)
    private String reviewReason;

        @Column(name = "corrected_at_utc")
        private LocalDateTime correctedAtUtc;

        @Column(name = "correction_reason", length = 1000)
        private String correctionReason;

    @Column(name = "created_at_utc", nullable = false)
    private LocalDateTime createdAtUtc;

    @Column(name = "updated_at_utc", nullable = false)
    private LocalDateTime updatedAtUtc;

        @Column(name = "attendance_day_status", length = 20)
        private String attendanceDayStatus; // PRESENT, LATE, HALF_DAY, ABSENT

        @Column(name = "was_late", nullable = false)
        private boolean wasLate;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public EmployeeAccount getEmployee() {
        return employee;
    }

    public void setEmployee(EmployeeAccount employee) {
        this.employee = employee;
    }

    public LocalDate getWorkday() {
        return workday;
    }

    public void setWorkday(LocalDate workday) {
        this.workday = workday;
    }

    public LocalDateTime getClockInAtUtc() {
        return clockInAtUtc;
    }

    public void setClockInAtUtc(LocalDateTime clockInAtUtc) {
        this.clockInAtUtc = clockInAtUtc;
    }

    public LocalDateTime getClockOutAtUtc() {
        return clockOutAtUtc;
    }

    public void setClockOutAtUtc(LocalDateTime clockOutAtUtc) {
        this.clockOutAtUtc = clockOutAtUtc;
    }

    public String getTimezoneId() {
        return timezoneId;
    }

    public void setTimezoneId(String timezoneId) {
        this.timezoneId = timezoneId;
    }

    public String getClockInSource() {
        return clockInSource;
    }

    public void setClockInSource(String clockInSource) {
        this.clockInSource = clockInSource;
    }

    public String getClockOutSource() {
        return clockOutSource;
    }

    public void setClockOutSource(String clockOutSource) {
        this.clockOutSource = clockOutSource;
    }

    public LocalDateTime getAutoClosedAtUtc() {
        return autoClosedAtUtc;
    }

    public void setAutoClosedAtUtc(LocalDateTime autoClosedAtUtc) {
        this.autoClosedAtUtc = autoClosedAtUtc;
    }

    public String getAutoClosePolicyVersion() {
        return autoClosePolicyVersion;
    }

    public void setAutoClosePolicyVersion(String autoClosePolicyVersion) {
        this.autoClosePolicyVersion = autoClosePolicyVersion;
    }

    public boolean isNeedsReview() {
        return needsReview;
    }

    public void setNeedsReview(boolean needsReview) {
        this.needsReview = needsReview;
    }

    public String getReviewReason() {
        return reviewReason;
    }

    public void setReviewReason(String reviewReason) {
        this.reviewReason = reviewReason;
    }

        public LocalDateTime getCorrectedAtUtc() {
            return correctedAtUtc;
        }

        public void setCorrectedAtUtc(LocalDateTime correctedAtUtc) {
            this.correctedAtUtc = correctedAtUtc;
        }

        public String getCorrectionReason() {
            return correctionReason;
        }

        public void setCorrectionReason(String correctionReason) {
            this.correctionReason = correctionReason;
        }

    public LocalDateTime getCreatedAtUtc() {
        return createdAtUtc;
    }

    public void setCreatedAtUtc(LocalDateTime createdAtUtc) {
        this.createdAtUtc = createdAtUtc;
    }

    public LocalDateTime getUpdatedAtUtc() {
        return updatedAtUtc;
    }

    public void setUpdatedAtUtc(LocalDateTime updatedAtUtc) {
        this.updatedAtUtc = updatedAtUtc;
    }

        public String getAttendanceDayStatus() {
            return attendanceDayStatus;
        }

        public void setAttendanceDayStatus(String attendanceDayStatus) {
            this.attendanceDayStatus = attendanceDayStatus;
        }

        public boolean isWasLate() {
            return wasLate;
        }

        public void setWasLate(boolean wasLate) {
            this.wasLate = wasLate;
        }
}
