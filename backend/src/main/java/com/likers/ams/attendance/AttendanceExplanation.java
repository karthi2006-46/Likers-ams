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

import java.time.LocalDateTime;

@Entity
@Table(name = "attendance_explanation")
public class AttendanceExplanation {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "attendance_day_result_id", nullable = false)
    private AttendanceDayResult attendanceDayResult;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "employee_id", nullable = false)
    private EmployeeAccount employee;

    @Column(nullable = false, length = 1000)
    private String reason;

    @Column(name = "supporting_note", length = 4000)
    private String supportingNote;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AttendanceExplanationDecision decision = AttendanceExplanationDecision.PENDING;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reviewer_id")
    private EmployeeAccount reviewer;

    @Column(name = "reviewed_at_utc")
    private LocalDateTime reviewedAtUtc;

    @Column(name = "reviewer_reason", length = 1000)
    private String reviewerReason;

    @Column(name = "created_at_utc", nullable = false)
    private LocalDateTime createdAtUtc;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public AttendanceDayResult getAttendanceDayResult() { return attendanceDayResult; }
    public void setAttendanceDayResult(AttendanceDayResult attendanceDayResult) { this.attendanceDayResult = attendanceDayResult; }
    public EmployeeAccount getEmployee() { return employee; }
    public void setEmployee(EmployeeAccount employee) { this.employee = employee; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public String getSupportingNote() { return supportingNote; }
    public void setSupportingNote(String supportingNote) { this.supportingNote = supportingNote; }
    public AttendanceExplanationDecision getDecision() { return decision; }
    public void setDecision(AttendanceExplanationDecision decision) { this.decision = decision; }
    public EmployeeAccount getReviewer() { return reviewer; }
    public void setReviewer(EmployeeAccount reviewer) { this.reviewer = reviewer; }
    public LocalDateTime getReviewedAtUtc() { return reviewedAtUtc; }
    public void setReviewedAtUtc(LocalDateTime reviewedAtUtc) { this.reviewedAtUtc = reviewedAtUtc; }
    public String getReviewerReason() { return reviewerReason; }
    public void setReviewerReason(String reviewerReason) { this.reviewerReason = reviewerReason; }
    public LocalDateTime getCreatedAtUtc() { return createdAtUtc; }
    public void setCreatedAtUtc(LocalDateTime createdAtUtc) { this.createdAtUtc = createdAtUtc; }
}
