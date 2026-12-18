package com.likers.ams.notification;

import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.notification.api.NotificationPageResponse;
import com.likers.ams.notification.api.NotificationResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Service
public class NotificationService {
    private final NotificationRepository notificationRepository;
    private final EmployeeAccountRepository employeeAccountRepository;
    private final Clock clock;

    public NotificationService(
            NotificationRepository notificationRepository,
            EmployeeAccountRepository employeeAccountRepository,
            Clock clock
    ) {
        this.notificationRepository = notificationRepository;
        this.employeeAccountRepository = employeeAccountRepository;
        this.clock = clock;
    }

    @Transactional
    public void notifyEmployee(
            Long employeeId,
            String category,
            String title,
            String message,
            String idempotencyKey
    ) {
        if (notificationRepository.existsByEmployeeIdAndIdempotencyKey(employeeId, idempotencyKey)) {
            return;
        }
        Notification notification = new Notification();
        notification.setEmployee(employeeAccountRepository.getReferenceById(employeeId));
        notification.setCategory(category);
        notification.setTitle(title);
        notification.setMessage(message);
        notification.setIdempotencyKey(idempotencyKey);
        notification.setCreatedAtUtc(utcNow());
        notificationRepository.save(notification);
    }

    @Transactional(readOnly = true)
    public NotificationPageResponse list(Long employeeId, Pageable pageable) {
        Page<Notification> notifications =
                notificationRepository.findByEmployeeIdOrderByCreatedAtUtcDescIdDesc(employeeId, pageable);
        return new NotificationPageResponse(
                notifications.getContent().stream().map(this::toResponse).toList(),
                notifications.getNumber(),
                notifications.getSize(),
                notifications.getTotalElements(),
                notifications.getTotalPages()
        );
    }

    @Transactional
    public NotificationResponse markRead(Long employeeId, Long notificationId) {
        Notification notification = notificationRepository.findByIdAndEmployeeId(notificationId, employeeId)
                .orElseThrow(() -> new NotificationNotFoundException(notificationId));
        if (notification.getReadAtUtc() == null) {
            notification.setReadAtUtc(utcNow());
        }
        return toResponse(notification);
    }

    private NotificationResponse toResponse(Notification notification) {
        return new NotificationResponse(
                notification.getId(),
                notification.getCategory(),
                notification.getTitle(),
                notification.getMessage(),
                notification.getCreatedAtUtc(),
                notification.getReadAtUtc()
        );
    }

    private LocalDateTime utcNow() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }
}
