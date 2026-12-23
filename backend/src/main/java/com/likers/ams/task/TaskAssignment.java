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

import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity
@Table(name = "task_assignment")
public class TaskAssignment {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "task_id", nullable = false)
    private Task task;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "employee_id", nullable = false)
    private EmployeeAccount employee;

    @Column(name = "task_title_snapshot", nullable = false, length = 240)
    private String taskTitleSnapshot;

    @Column(name = "scheduled_for", nullable = false)
    private LocalDate scheduledFor;

    /** Extension-adjusted due date; falls back to the task's due date when null. */
    @Column(name = "effective_due_on")
    private LocalDate effectiveDueOn;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private TaskAssignmentStatus status;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "assigned_by", nullable = false)
    private EmployeeAccount assignedBy;

    @Column(name = "assigned_at_utc", nullable = false)
    private LocalDateTime assignedAtUtc;

    @Column(name = "updated_at_utc", nullable = false)
    private LocalDateTime updatedAtUtc;

    /** Set by an Admin when the submitted work is accepted; null while awaiting the Admin check. */
    @Column(name = "completed_at_utc")
    private LocalDateTime completedAtUtc;

    /** Nullable on purpose: rows backfilled by V2 have no recorded Admin. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "completed_by")
    private EmployeeAccount completedBy;

    @Column(name = "admin_note", length = 1000)
    private String adminNote;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Task getTask() {
        return task;
    }

    public void setTask(Task task) {
        this.task = task;
    }

    public EmployeeAccount getEmployee() {
        return employee;
    }

    public void setEmployee(EmployeeAccount employee) {
        this.employee = employee;
    }

    public String getTaskTitleSnapshot() {
        return taskTitleSnapshot;
    }

    public void setTaskTitleSnapshot(String taskTitleSnapshot) {
        this.taskTitleSnapshot = taskTitleSnapshot;
    }

    public LocalDate getScheduledFor() {
        return scheduledFor;
    }

    public LocalDate getEffectiveDueOn() {
        return effectiveDueOn;
    }

    public void setEffectiveDueOn(LocalDate effectiveDueOn) {
        this.effectiveDueOn = effectiveDueOn;
    }

    public void setScheduledFor(LocalDate scheduledFor) {
        this.scheduledFor = scheduledFor;
    }

    public TaskAssignmentStatus getStatus() {
        return status;
    }

    public void setStatus(TaskAssignmentStatus status) {
        this.status = status;
    }

    public EmployeeAccount getAssignedBy() {
        return assignedBy;
    }

    public void setAssignedBy(EmployeeAccount assignedBy) {
        this.assignedBy = assignedBy;
    }

    public LocalDateTime getAssignedAtUtc() {
        return assignedAtUtc;
    }

    public void setAssignedAtUtc(LocalDateTime assignedAtUtc) {
        this.assignedAtUtc = assignedAtUtc;
    }

    public LocalDateTime getUpdatedAtUtc() {
        return updatedAtUtc;
    }

    public void setUpdatedAtUtc(LocalDateTime updatedAtUtc) {
        this.updatedAtUtc = updatedAtUtc;
    }

    public LocalDateTime getCompletedAtUtc() {
        return completedAtUtc;
    }

    public void setCompletedAtUtc(LocalDateTime completedAtUtc) {
        this.completedAtUtc = completedAtUtc;
    }

    public EmployeeAccount getCompletedBy() {
        return completedBy;
    }

    public void setCompletedBy(EmployeeAccount completedBy) {
        this.completedBy = completedBy;
    }

    public String getAdminNote() {
        return adminNote;
    }

    public void setAdminNote(String adminNote) {
        this.adminNote = adminNote;
    }

    /** Completed means an Admin accepted the work; backfilled legacy DONE rows count too. */
    public boolean isCompleted() {
        return completedAtUtc != null;
    }

    /** DONE without completed_at_utc: the employee submitted it and the Admin has not decided yet. */
    public boolean isAwaitingAdminCheck() {
        return status == TaskAssignmentStatus.DONE && completedAtUtc == null;
    }
}
