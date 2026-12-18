package com.likers.ams.notification;

import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.List;

public interface NotificationDeliveryRepository extends JpaRepository<NotificationDelivery, Long> {
    List<NotificationDelivery> findByChannelAndStatusOrderByCreatedAtUtcAsc(
            NotificationChannel channel,
            NotificationDeliveryStatus status,
            Pageable pageable
    );

    long countByChannelAndStatusAndSentAtUtcBetween(
            NotificationChannel channel,
            NotificationDeliveryStatus status,
            LocalDateTime fromUtc,
            LocalDateTime toUtc
    );
}
