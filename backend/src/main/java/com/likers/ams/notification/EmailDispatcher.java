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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Scheduled email dispatcher (never called from an HTTP request). Respects the
 * daily quota in the company timezone, sends critical notifications first,
 * retries up to 5 attempts and then marks the delivery FAILED. A mail outage
 * only updates delivery rows - it can never break sign-in, clock-in, breaks or
 * corrections.
 */
@Service
public class EmailDispatcher {
    private static final Logger log = LoggerFactory.getLogger(EmailDispatcher.class);
    private static final int MAX_ATTEMPTS = 5;
    private static final int BATCH_SIZE = 50;
    private static final int MAX_ERROR_LENGTH = 500;

    private final NotificationDeliveryRepository deliveryRepository;
    private final EmailSender emailSender;
    private final EmailTemplates emailTemplates;
    private final Clock clock;
    private final String companyTimeZone;
    private final int dailyLimit;
    private final boolean emailEnabled;

    public EmailDispatcher(
            NotificationDeliveryRepository deliveryRepository,
            EmailSender emailSender,
            EmailTemplates emailTemplates,
            Clock clock,
            @Value("${ams.company-time-zone:}") String companyTimeZone,
            @Value("${ams.notifications.email.daily-limit:90}") int dailyLimit,
            @Value("${ams.notifications.email.enabled:false}") boolean emailEnabled
    ) {
        this.deliveryRepository = deliveryRepository;
        this.emailSender = emailSender;
        this.emailTemplates = emailTemplates;
        this.clock = clock;
        this.companyTimeZone = companyTimeZone;
        this.dailyLimit = dailyLimit;
        this.emailEnabled = emailEnabled;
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

        List<NotificationDelivery> pending = new ArrayList<>(
                deliveryRepository.findByChannelAndStatusOrderByCreatedAtUtcAsc(
                        NotificationChannel.EMAIL,
                        NotificationDeliveryStatus.PENDING,
                        PageRequest.of(0, BATCH_SIZE)
                ));
        pending.sort(Comparator.comparingInt(delivery ->
                NotificationService.isCritical(delivery.getNotification().getCategory()) ? 0 : 1));

        LocalDateTime nowUtc = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        for (NotificationDelivery delivery : pending) {
            if (sentToday >= dailyLimit) {
                // Quota reached: the rest stays PENDING for the next day.
                break;
            }
            try {
                emailSender.send(emailTemplates.from(delivery.getNotification()));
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

    private String truncate(String value) {
        if (value == null) {
            return null;
        }
        return value.length() <= MAX_ERROR_LENGTH ? value : value.substring(0, MAX_ERROR_LENGTH);
    }
}
