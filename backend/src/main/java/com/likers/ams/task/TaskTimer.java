package com.likers.ams.task;

import com.likers.ams.attendance.AttendanceSession;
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
@Table(name = "task_timer")
public class TaskTimer {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "task_assignment_id", nullable = false)
    private TaskAssignment taskAssignment;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "employee_id", nullable = false)
    private EmployeeAccount employee;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "attendance_session_id", nullable = false)
    private AttendanceSession attendanceSession;

    @Column(name = "started_at_utc", nullable = false)
    private LocalDateTime startedAtUtc;

    @Column(name = "ended_at_utc")
    private LocalDateTime endedAtUtc;

    @Enumerated(EnumType.STRING)
    @Column(name = "end_reason", length = 24)
    private TaskTimerEndReason endReason;

    @Column(name = "created_at_utc", nullable = false)
    private LocalDateTime createdAtUtc;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public TaskAssignment getTaskAssignment() {
        return taskAssignment;
    }

    public void setTaskAssignment(TaskAssignment taskAssignment) {
        this.taskAssignment = taskAssignment;
    }

    public EmployeeAccount getEmployee() {
        return employee;
    }

    public void setEmployee(EmployeeAccount employee) {
        this.employee = employee;
    }

    public AttendanceSession getAttendanceSession() {
        return attendanceSession;
    }

    public void setAttendanceSession(AttendanceSession attendanceSession) {
        this.attendanceSession = attendanceSession;
    }

    public LocalDateTime getStartedAtUtc() {
        return startedAtUtc;
    }

    public void setStartedAtUtc(LocalDateTime startedAtUtc) {
        this.startedAtUtc = startedAtUtc;
    }

    public LocalDateTime getEndedAtUtc() {
        return endedAtUtc;
    }

    public void setEndedAtUtc(LocalDateTime endedAtUtc) {
        this.endedAtUtc = endedAtUtc;
    }

    public TaskTimerEndReason getEndReason() {
        return endReason;
    }

    public void setEndReason(TaskTimerEndReason endReason) {
        this.endReason = endReason;
    }

    public LocalDateTime getCreatedAtUtc() {
        return createdAtUtc;
    }

    public void setCreatedAtUtc(LocalDateTime createdAtUtc) {
        this.createdAtUtc = createdAtUtc;
    }
}
