package com.likers.ams.audit;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.LocalDateTime;
import java.util.Map;

@Entity
@Table(name = "audit_log")
public class AuditLog {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "actor_id")
    private Long actorId;

    @Column(nullable = false, length = 100)
    private String action;

    @Column(name = "entity_type", nullable = false, length = 80)
    private String entityType;

    @Column(name = "entity_id", nullable = false, length = 100)
    private String entityId;

    @Column(name = "occurred_at_utc", nullable = false)
    private LocalDateTime occurredAtUtc;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "before_values")
    private Map<String, Object> beforeValues;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "after_values")
    private Map<String, Object> afterValues;

    @Column(length = 1000)
    private String reason;

    @Column(name = "request_correlation_id", length = 100)
    private String requestCorrelationId;

    protected AuditLog() {
    }

    public AuditLog(
            Long actorId,
            String action,
            String entityType,
            String entityId,
            LocalDateTime occurredAtUtc,
            Map<String, Object> beforeValues,
            Map<String, Object> afterValues
    ) {
        this(actorId, action, entityType, entityId, occurredAtUtc, beforeValues, afterValues, null);
    }

    public AuditLog(
            Long actorId,
            String action,
            String entityType,
            String entityId,
            LocalDateTime occurredAtUtc,
            Map<String, Object> beforeValues,
            Map<String, Object> afterValues,
            String reason
    ) {
        this.actorId = actorId;
        this.action = action;
        this.entityType = entityType;
        this.entityId = entityId;
        this.occurredAtUtc = occurredAtUtc;
        this.beforeValues = beforeValues;
        this.afterValues = afterValues;
        this.reason = reason;
    }

    public Long getId() {
        return id;
    }

    public Long getActorId() {
        return actorId;
    }

    public String getAction() {
        return action;
    }

    public String getEntityType() {
        return entityType;
    }

    public String getEntityId() {
        return entityId;
    }

    public LocalDateTime getOccurredAtUtc() {
        return occurredAtUtc;
    }

    public Map<String, Object> getBeforeValues() {
        return beforeValues;
    }

    public Map<String, Object> getAfterValues() {
        return afterValues;
    }

    public String getReason() {
        return reason;
    }

    public String getRequestCorrelationId() {
        return requestCorrelationId;
    }
}
