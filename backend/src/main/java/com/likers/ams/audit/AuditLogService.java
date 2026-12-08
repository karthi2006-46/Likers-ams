package com.likers.ams.audit;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Map;

@Service
public class AuditLogService {
    private final AuditLogRepository auditLogRepository;
    private final Clock clock;

    public AuditLogService(AuditLogRepository auditLogRepository, Clock clock) {
        this.auditLogRepository = auditLogRepository;
        this.clock = clock;
    }

    @Transactional
    public void record(
            Long actorId,
            String action,
            String entityType,
            String entityId,
            Map<String, Object> beforeValues,
            Map<String, Object> afterValues
    ) {
        record(actorId, action, entityType, entityId, beforeValues, afterValues, null);
    }

    @Transactional
    public void record(
            Long actorId,
            String action,
            String entityType,
            String entityId,
            Map<String, Object> beforeValues,
            Map<String, Object> afterValues,
            String reason
    ) {
        auditLogRepository.save(new AuditLog(
                actorId,
                action,
                entityType,
                entityId,
                LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC),
                beforeValues,
                afterValues,
                reason
        ));
    }
}
