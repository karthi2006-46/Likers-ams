package com.likers.ams.audit;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Locale;

@Service
public class AuditLogQueryService {
    private final AuditLogRepository auditLogRepository;

    public AuditLogQueryService(AuditLogRepository auditLogRepository) {
        this.auditLogRepository = auditLogRepository;
    }

    @Transactional(readOnly = true)
    public AuditLogPageResponse search(
            LocalDate from,
            LocalDate to,
            Long actorId,
            String action,
            String entityType,
            Pageable pageable
    ) {
        if (from != null && to != null && to.isBefore(from)) {
            throw new IllegalArgumentException("Audit date range is invalid.");
        }
        LocalDateTime fromUtc = from == null ? null : from.atStartOfDay();
        LocalDateTime toUtcExclusive = to == null ? null : to.plusDays(1).atStartOfDay();
        String normalizedEntityType = normalize(entityType);
        Page<AuditLog> entries = auditLogRepository.search(
                fromUtc,
                toUtcExclusive,
                actorId,
                normalize(action),
                normalizedEntityType == null ? null : normalizedEntityType.toUpperCase(Locale.ROOT),
                pageable
        );
        return AuditLogPageResponse.from(entries);
    }

    private String normalize(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }
}
