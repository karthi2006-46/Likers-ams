package com.likers.ams.task;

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

/** Due-date extension request for one task assignment (Policy 5.2). */
@Entity
@Table(name = "task_extension_request")
public class TaskExtensionRequest {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "task_assignment_id", nullable = false)
    private TaskAssignment taskAssignment;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "employee_id", nullable = false)
    private EmployeeAccount employee;

    @Column(name = "requested_days", nullable = false)
    private int requestedDays;

    @Column(name = "approved_days")
    private Integer approvedDays;

    @Column(name = "reason", nullable = false, length = 1000)
    private String reason;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private TaskExtensionStatus status;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "reviewed_by")
    private EmployeeAccount reviewedBy;

    @Column(name = "reviewed_at_utc")
    private LocalDateTime reviewedAtUtc;

    @Column(name = "reviewer_reason", length = 1000)
    private String reviewerReason;

    @Column(name = "requested_at_utc", nullable = false)
    private LocalDateTime requestedAtUtc;

    @Column(name = "updated_at_utc", nullable = false)
    private LocalDateTime updatedAtUtc;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public TaskAssignment getTaskAssignment() { return taskAssignment; }
    public void setTaskAssignment(TaskAssignment taskAssignment) { this.taskAssignment = taskAssignment; }
    public EmployeeAccount getEmployee() { return employee; }
    public void setEmployee(EmployeeAccount employee) { this.employee = employee; }
    public int getRequestedDays() { return requestedDays; }
    public void setRequestedDays(int requestedDays) { this.requestedDays = requestedDays; }
    public Integer getApprovedDays() { return approvedDays; }
    public void setApprovedDays(Integer approvedDays) { this.approvedDays = approvedDays; }
    public String getReason() { return reason; }
    public void setReason(String reason) { this.reason = reason; }
    public TaskExtensionStatus getStatus() { return status; }
    public void setStatus(TaskExtensionStatus status) { this.status = status; }
    public EmployeeAccount getReviewedBy() { return reviewedBy; }
    public void setReviewedBy(EmployeeAccount reviewedBy) { this.reviewedBy = reviewedBy; }
    public LocalDateTime getReviewedAtUtc() { return reviewedAtUtc; }
    public void setReviewedAtUtc(LocalDateTime reviewedAtUtc) { this.reviewedAtUtc = reviewedAtUtc; }
    public String getReviewerReason() { return reviewerReason; }
    public void setReviewerReason(String reviewerReason) { this.reviewerReason = reviewerReason; }
    public LocalDateTime getRequestedAtUtc() { return requestedAtUtc; }
    public void setRequestedAtUtc(LocalDateTime requestedAtUtc) { this.requestedAtUtc = requestedAtUtc; }
    public LocalDateTime getUpdatedAtUtc() { return updatedAtUtc; }
    public void setUpdatedAtUtc(LocalDateTime updatedAtUtc) { this.updatedAtUtc = updatedAtUtc; }
}
