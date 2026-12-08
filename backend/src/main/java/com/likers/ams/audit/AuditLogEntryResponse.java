package com.likers.ams.audit;

import java.time.LocalDateTime;
import java.util.Map;

public record AuditLogEntryResponse(
        Long id,
        Long actorId,
        String action,
        String entityType,
        String entityId,
        LocalDateTime occurredAtUtc,
        Map<String, Object> beforeValues,
        Map<String, Object> afterValues,
        String reason
) {
    public static AuditLogEntryResponse from(AuditLog entry) {
        return new AuditLogEntryResponse(
                entry.getId(),
                entry.getActorId(),
                entry.getAction(),
                entry.getEntityType(),
                entry.getEntityId(),
                entry.getOccurredAtUtc(),
                entry.getBeforeValues(),
                entry.getAfterValues(),
                entry.getReason()
        );
    }
}
