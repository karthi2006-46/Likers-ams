package com.likers.ams.auth;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.LocalDateTime;

@Entity
@Table(name = "auth_event")
public class AuthEvent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "employee_id")
    private Long employeeId;

    @Column(name = "attempted_login_id", length = 100)
    private String attemptedLoginId;

    @Enumerated(EnumType.STRING)
    @Column(name = "event_type", nullable = false, length = 32)
    private AuthEventType eventType;

    @Column(name = "occurred_at_utc", nullable = false)
    private LocalDateTime occurredAtUtc;

    protected AuthEvent() {
    }

    public AuthEvent(
            Long employeeId,
            String attemptedLoginId,
            AuthEventType eventType,
            LocalDateTime occurredAtUtc
    ) {
        this.employeeId = employeeId;
        this.attemptedLoginId = attemptedLoginId;
        this.eventType = eventType;
        this.occurredAtUtc = occurredAtUtc;
    }

    public Long getId() {
        return id;
    }

    public Long getEmployeeId() {
        return employeeId;
    }

    public String getAttemptedLoginId() {
        return attemptedLoginId;
    }

    public AuthEventType getEventType() {
        return eventType;
    }

    public LocalDateTime getOccurredAtUtc() {
        return occurredAtUtc;
    }
}
