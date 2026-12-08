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

import java.time.LocalDateTime;

@Entity
@Table(name = "attendance_break")
public class AttendanceBreak {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "attendance_session_id", nullable = false)
    private AttendanceSession attendanceSession;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "employee_id", nullable = false)
    private EmployeeAccount employee;

    @Column(name = "started_at_utc", nullable = false)
    private LocalDateTime startedAtUtc;

    @Column(name = "ended_at_utc")
    private LocalDateTime endedAtUtc;

    @Column(name = "start_source", nullable = false, length = 40)
    private String startSource;

    @Column(name = "end_source", length = 40)
    private String endSource;

    @Column(name = "created_at_utc", nullable = false)
    private LocalDateTime createdAtUtc;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public AttendanceSession getAttendanceSession() {
        return attendanceSession;
    }

    public void setAttendanceSession(AttendanceSession attendanceSession) {
        this.attendanceSession = attendanceSession;
    }

    public EmployeeAccount getEmployee() {
        return employee;
    }

    public void setEmployee(EmployeeAccount employee) {
        this.employee = employee;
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

    public String getStartSource() {
        return startSource;
    }

    public void setStartSource(String startSource) {
        this.startSource = startSource;
    }

    public String getEndSource() {
        return endSource;
    }

    public void setEndSource(String endSource) {
        this.endSource = endSource;
    }

    public LocalDateTime getCreatedAtUtc() {
        return createdAtUtc;
    }

    public void setCreatedAtUtc(LocalDateTime createdAtUtc) {
        this.createdAtUtc = createdAtUtc;
    }
}
