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

    Optional<Notification> findByIdAndEmployeeId(Long id, Long employeeId);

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
