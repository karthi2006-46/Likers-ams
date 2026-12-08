package com.likers.ams.audit;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

public interface AuditLogRepository extends Repository<AuditLog, Long> {
    <S extends AuditLog> S save(S entity);

    @Query("""
            select auditLog from AuditLog auditLog
            where (:fromUtc is null or auditLog.occurredAtUtc >= :fromUtc)
              and (:toUtcExclusive is null or auditLog.occurredAtUtc < :toUtcExclusive)
              and (:actorId is null or auditLog.actorId = :actorId)
              and (:action is null or auditLog.action = :action)
              and (:entityType is null or auditLog.entityType = :entityType)
            """)
    Page<AuditLog> search(
            @Param("fromUtc") java.time.LocalDateTime fromUtc,
            @Param("toUtcExclusive") java.time.LocalDateTime toUtcExclusive,
            @Param("actorId") Long actorId,
            @Param("action") String action,
            @Param("entityType") String entityType,
            Pageable pageable
    );
}
