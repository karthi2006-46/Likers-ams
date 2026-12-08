package com.likers.ams.notification;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface NotificationRepository extends JpaRepository<Notification, Long> {
    Page<Notification> findByEmployeeIdOrderByCreatedAtUtcDescIdDesc(Long employeeId, Pageable pageable);

    Optional<Notification> findByIdAndEmployeeId(Long id, Long employeeId);

    boolean existsByEmployeeIdAndIdempotencyKey(Long employeeId, String idempotencyKey);
}
