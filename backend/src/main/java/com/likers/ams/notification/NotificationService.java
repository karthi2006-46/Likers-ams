package com.likers.ams.notification;

import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.notification.api.NotificationPageResponse;
import com.likers.ams.notification.api.NotificationPreferenceResponse;
import com.likers.ams.notification.api.NotificationResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;

/**
 * Single notification entry point. Every notification creates an IN_APP delivery
 * only; an EMAIL delivery is created only when the caller explicitly passes
 * {@code includeEmail = true} with a welcome idempotency key (WelcomeEmailService).
 * All other events are in-app only.
 */
@Service
public class NotificationService {
    /** Categories the preferences API knows about. */
    public static final List<String> KNOWN_CATEGORIES =
            List.of("ATTENDANCE", "ACCOUNT", "TASK", "REPORT", "LEAVE");

    /** Stable idempotency key prefix for password-free welcome notifications. */
    public static final String WELCOME_KEY_PREFIX = "WELCOME:";

    private final NotificationRepository notificationRepository;
    private final EmployeeAccountRepository employeeAccountRepository;
    private final NotificationDeliveryRepository deliveryRepository;
    private final NotificationPreferenceRepository preferenceRepository;
    private final Clock clock;

    public NotificationService(
            NotificationRepository notificationRepository,
            EmployeeAccountRepository employeeAccountRepository,
            NotificationDeliveryRepository deliveryRepository,
            NotificationPreferenceRepository preferenceRepository,
            Clock clock
    ) {
        this.notificationRepository = notificationRepository;
        this.employeeAccountRepository = employeeAccountRepository;
        this.deliveryRepository = deliveryRepository;
        this.preferenceRepository = preferenceRepository;
        this.clock = clock;
    }

    /** Default: creates the notification with an IN_APP delivery only. */
    @Transactional
    public void notifyEmployee(
            Long employeeId,
            String category,
            String title,
            String message,
            String idempotencyKey
    ) {
        notifyEmployee(employeeId, category, title, message, idempotencyKey, false);
    }

    /**
     * Explicit email opt-in. Only the welcome flow (WELCOME: idempotency key)
     * may request an EMAIL delivery; all other events stay in-app only even if
     * a caller passes true.
     */
    @Transactional
    public void notifyEmployee(
            Long employeeId,
            String category,
            String title,
            String message,
            String idempotencyKey,
            boolean includeEmail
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
        Notification saved = notificationRepository.save(notification);

        LocalDateTime now = utcNow();
        NotificationDelivery inApp = new NotificationDelivery();
        inApp.setNotification(saved);
        inApp.setChannel(NotificationChannel.IN_APP);
        inApp.setStatus(NotificationDeliveryStatus.SENT);
        inApp.setSentAtUtc(now);
        inApp.setCreatedAtUtc(now);
        deliveryRepository.save(inApp);

        if (includeEmail && idempotencyKey != null && idempotencyKey.startsWith(WELCOME_KEY_PREFIX)) {
            NotificationDelivery email = new NotificationDelivery();
            email.setNotification(saved);
            email.setChannel(NotificationChannel.EMAIL);
            email.setStatus(NotificationDeliveryStatus.PENDING);
            email.setCreatedAtUtc(now);
            deliveryRepository.save(email);
        }
    }

    @Transactional(readOnly = true)
    public NotificationPageResponse list(Long employeeId, Pageable pageable) {
        return list(employeeId, null, null, null, pageable);
    }

    @Transactional(readOnly = true)
    public NotificationPageResponse list(
            Long employeeId,
            LocalDateTime fromUtc,
            LocalDateTime toUtcExclusive,
            Boolean read,
            Pageable pageable
    ) {
        Page<Notification> notifications = notificationRepository.searchOwn(
                employeeId, fromUtc, toUtcExclusive, read, pageable);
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

    @Transactional(readOnly = true)
    public long unreadCount(Long employeeId) {
        return notificationRepository.countByEmployeeIdAndReadAtUtcIsNull(employeeId);
    }

    @Transactional
    public int markAllRead(Long employeeId) {
        return notificationRepository.markAllRead(employeeId, utcNow());
    }

    /** In-app preferences only; the email channel is no longer exposed. */
    @Transactional(readOnly = true)
    public List<NotificationPreferenceResponse> preferences(Long employeeId) {
        return KNOWN_CATEGORIES.stream()
                .map(category -> new NotificationPreferenceResponse(
                        category,
                        NotificationChannel.IN_APP,
                        storedEnabled(employeeId, category),
                        isCritical(category)
                ))
                .toList();
    }

    @Transactional
    public NotificationPreferenceResponse updatePreference(
            Long employeeId,
            String category,
            NotificationChannel channel,
            boolean enabled
    ) {
        if (channel != NotificationChannel.IN_APP) {
            throw new NotificationPreferenceException("Only in-app notification preferences are supported.");
        }
        if (!KNOWN_CATEGORIES.contains(category)) {
            throw new NotificationPreferenceException("Unknown notification category: " + category);
        }
        if (!enabled && isCritical(category)) {
            throw new NotificationPreferenceException("Critical notifications cannot be disabled.");
        }
        NotificationPreference preference = preferenceRepository
                .findByEmployee_IdAndCategoryAndChannel(employeeId, category, channel)
                .orElseGet(() -> {
                    NotificationPreference created = new NotificationPreference();
                    created.setEmployee(employeeAccountRepository.getReferenceById(employeeId));
                    created.setCategory(category);
                    created.setChannel(channel);
                    return created;
                });
        preference.setEnabled(enabled);
        preference.setUpdatedAtUtc(utcNow());
        preferenceRepository.save(preference);
        return new NotificationPreferenceResponse(category, channel, enabled, isCritical(category));
    }

    public static boolean isCritical(String category) {
        return category != null && (category.startsWith("ATTENDANCE") || category.startsWith("ACCOUNT"));
    }

    private boolean storedEnabled(Long employeeId, String category) {
        boolean preferred = preferenceRepository
                .findByEmployee_IdAndCategoryAndChannel(employeeId, category, NotificationChannel.IN_APP)
                .map(NotificationPreference::isEnabled)
                .orElse(true);
        return isCritical(category) || preferred;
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
