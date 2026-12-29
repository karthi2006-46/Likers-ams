package com.likers.ams.notification;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;

public interface NotificationRepository extends JpaRepository<Notification, Long> {
    Page<Notification> findByEmployeeIdOrderByCreatedAtUtcDescIdDesc(Long employeeId, Pageable pageable);

    @Query("""
            select notification from Notification notification
            where notification.employee.id = :employeeId
              and (:fromUtc is null or notification.createdAtUtc >= :fromUtc)
              and (:toUtc is null or notification.createdAtUtc < :toUtc)
              and (:read is null
                   or (:read = true and notification.readAtUtc is not null)
                   or (:read = false and notification.readAtUtc is null))
            order by notification.createdAtUtc desc, notification.id desc
            """)
    Page<Notification> searchOwn(
            @Param("employeeId") Long employeeId,
            @Param("fromUtc") LocalDateTime fromUtc,
            @Param("toUtc") LocalDateTime toUtc,
            @Param("read") Boolean read,
            Pageable pageable
    );

    Optional<Notification> findByIdAndEmployeeId(Long id, Long employeeId);

    Optional<Notification> findByEmployeeIdAndIdempotencyKey(Long employeeId, String idempotencyKey);

    boolean existsByEmployeeIdAndIdempotencyKey(Long employeeId, String idempotencyKey);

    long countByEmployeeIdAndReadAtUtcIsNull(Long employeeId);

    @Modifying
    @Query("""
            update Notification notification
            set notification.readAtUtc = :readAtUtc
            where notification.employee.id = :employeeId and notification.readAtUtc is null
            """)
    int markAllRead(@Param("employeeId") Long employeeId, @Param("readAtUtc") LocalDateTime readAtUtc);
}
