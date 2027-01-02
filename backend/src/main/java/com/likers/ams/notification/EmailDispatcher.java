package com.likers.ams.notification;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Scheduled dispatcher for welcome emails only (never called from an HTTP request).
 * Respects the daily quota in the company timezone, retries up to 5 attempts and
 * then marks the delivery FAILED. Welcome emails use an in-memory transient body
 * store so that a temporary password is never persisted; if that body expires or
 * is lost on restart, the delivery fails with BODY_EXPIRED instead of sending a
 * placeholder. All other notifications are in-app only: any EMAIL delivery that
 * does not belong to an allowed welcome flow is ignored untouched (not sent,
 * retried, counted or modified), so old PENDING rows cannot be sent later.
 */
@Service
public class EmailDispatcher {
    public static final String BODY_EXPIRED = "BODY_EXPIRED";
    public static final String DEFAULT_ALLOWED_KINDS = "WELCOME";

    private static final Logger log = LoggerFactory.getLogger(EmailDispatcher.class);
    private static final int MAX_ATTEMPTS = 5;
    private static final int BATCH_SIZE = 50;
    private static final int MAX_ERROR_LENGTH = 500;

    private final NotificationDeliveryRepository deliveryRepository;
    private final EmailSender emailSender;
    private final TransientEmailBodyStore transientBodyStore;
    private final Clock clock;
    private final String companyTimeZone;
    private final int dailyLimit;
    private final boolean emailEnabled;
    private final Set<String> allowedKinds;

    public EmailDispatcher(
            NotificationDeliveryRepository deliveryRepository,
            EmailSender emailSender,
            TransientEmailBodyStore transientBodyStore,
            Clock clock,
            @Value("${ams.company-time-zone:}") String companyTimeZone,
            @Value("${ams.notifications.email.daily-limit:90}") int dailyLimit,
            @Value("${ams.notifications.email.enabled:false}") boolean emailEnabled,
            @Value("${ams.notifications.email.allowed-kinds:WELCOME}") String allowedKinds
    ) {
        this.deliveryRepository = deliveryRepository;
        this.emailSender = emailSender;
        this.transientBodyStore = transientBodyStore;
        this.clock = clock;
        this.companyTimeZone = companyTimeZone;
        this.dailyLimit = dailyLimit;
        this.emailEnabled = emailEnabled;
        this.allowedKinds = allowedKinds == null ? Set.of() : Arrays.stream(allowedKinds.split(","))
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .map(String::toUpperCase)
                .collect(Collectors.toUnmodifiableSet());
    }

    @Scheduled(cron = "${ams.notifications.email.dispatch-cron:0 * * * * *}")
    @Transactional
    public void dispatch() {
        if (!emailEnabled) {
            return;
        }
        ZoneId zone = ZoneId.of(companyTimeZone);
        LocalDate today = LocalDate.ofInstant(clock.instant(), zone);
        LocalDateTime startOfDay = today.atStartOfDay();
        LocalDateTime endOfDay = today.plusDays(1).atStartOfDay();
        long sentToday = deliveryRepository.countByChannelAndStatusAndSentAtUtcBetween(
                NotificationChannel.EMAIL,
                NotificationDeliveryStatus.SENT,
                startOfDay,
                endOfDay
        );
        if (sentToday >= dailyLimit) {
            return;
        }

        List<NotificationDelivery> pending = deliveryRepository.findByChannelAndStatusOrderByCreatedAtUtcAsc(
                NotificationChannel.EMAIL,
                NotificationDeliveryStatus.PENDING,
                PageRequest.of(0, BATCH_SIZE)
        );

        LocalDateTime nowUtc = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        for (NotificationDelivery delivery : pending) {
            if (!isAllowedKind(delivery)) {
                // Legacy or non-welcome EMAIL delivery: ignore untouched so it is
                // never sent, retried, counted or modified.
                continue;
            }
            if (sentToday >= dailyLimit) {
                // Quota reached: the rest stays PENDING for the next day.
                break;
            }
            Optional<EmailMessage> transientBody = transientBodyStore.get(delivery.getId());
            if (transientBody.isEmpty()) {
                delivery.setAttempts(delivery.getAttempts() + 1);
                delivery.setStatus(NotificationDeliveryStatus.FAILED);
                delivery.setLastError(BODY_EXPIRED);
                deliveryRepository.save(delivery);
                log.warn("Welcome email delivery {} could not be sent: body expired", delivery.getId());
                continue;
            }
            try {
                emailSender.send(transientBody.get());
                transientBodyStore.remove(delivery.getId());
                delivery.setAttempts(delivery.getAttempts() + 1);
                delivery.setStatus(NotificationDeliveryStatus.SENT);
                delivery.setSentAtUtc(nowUtc);
                delivery.setLastError(null);
                sentToday++;
            } catch (RuntimeException exception) {
                int attempts = delivery.getAttempts() + 1;
                delivery.setAttempts(attempts);
                delivery.setLastError(truncate(exception.getClass().getSimpleName()));
                if (attempts >= MAX_ATTEMPTS) {
                    transientBodyStore.remove(delivery.getId());
                    delivery.setStatus(NotificationDeliveryStatus.FAILED);
                }
                log.warn(
                        "Email delivery {} failed on attempt {}: {}",
                        delivery.getId(),
                        attempts,
                        exception.getClass().getSimpleName()
                );
            }
            deliveryRepository.save(delivery);
        }
    }

    private boolean isAllowedKind(NotificationDelivery delivery) {
        String key = delivery.getNotification() == null
                ? null : delivery.getNotification().getIdempotencyKey();
        if (key == null) {
            return false;
        }
        return allowedKinds.stream().anyMatch(kind ->
                "WELCOME".equals(kind) && key.startsWith(NotificationService.WELCOME_KEY_PREFIX));
    }

    private String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() <= MAX_ERROR_LENGTH ? value : value.substring(0, MAX_ERROR_LENGTH);
    }
}
