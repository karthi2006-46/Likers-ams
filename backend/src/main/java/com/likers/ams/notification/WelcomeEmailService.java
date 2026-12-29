package com.likers.ams.notification;

import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.notification.api.WelcomeEmailStatusResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.Optional;

/**
 * Creates the password-free welcome notification and holds the password-bearing
 * email body in the in-memory transient store until the existing EmailDispatcher
 * sends it. Never persists or logs the temporary password.
 */
@Service
public class WelcomeEmailService {
    public static final String WELCOME_TITLE = "Welcome to Likers AMS";
    public static final String WELCOME_IN_APP_MESSAGE =
            "Your account is ready. Sign in and set a new password at first sign-in.";
    public static final String WELCOME_EMAIL_FAILURE_MESSAGE =
            "Employee created, welcome email could not be sent. "
                    + "Share the password you set with the employee manually.";

    private static final Logger log = LoggerFactory.getLogger(WelcomeEmailService.class);
    private static final int MAX_LOG_FRAMES = 5;

    private final NotificationService notificationService;
    private final NotificationRepository notificationRepository;
    private final NotificationDeliveryRepository deliveryRepository;
    private final EmailTemplates emailTemplates;
    private final TransientEmailBodyStore transientBodyStore;
    private final boolean emailEnabled;
    private final String from;

    public WelcomeEmailService(
            NotificationService notificationService,
            NotificationRepository notificationRepository,
            NotificationDeliveryRepository deliveryRepository,
            EmailTemplates emailTemplates,
            TransientEmailBodyStore transientBodyStore,
            @Value("${ams.notifications.email.enabled:false}") boolean emailEnabled,
            @Value("${ams.notifications.email.from:}") String from
    ) {
        this.notificationService = notificationService;
        this.notificationRepository = notificationRepository;
        this.deliveryRepository = deliveryRepository;
        this.emailTemplates = emailTemplates;
        this.transientBodyStore = transientBodyStore;
        this.emailEnabled = emailEnabled;
        this.from = from;
    }

    /**
     * Called from the employee transaction's afterCommit callback. REQUIRES_NEW is
     * essential: during afterCommit Spring's JPA transaction manager still has the
     * committed EntityManagerHolder bound and marked active, so REQUIRED would
     * silently join that completed EntityManager and fail to persist the welcome
     * notification. REQUIRES_NEW suspends those stale resources and commits the
     * notification and delivery rows in a fresh transaction.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void prepare(EmployeeAccount saved, String temporaryPassword) {
        String key = NotificationService.WELCOME_KEY_PREFIX + saved.getId();
        try {
            boolean emailAvailable = emailEnabled && from != null && !from.isBlank();
            if (!emailAvailable) {
                log.info("Welcome email skipped for employee {}: email disabled or sender address not configured",
                        saved.getId());
                notificationService.notifyEmployee(
                        saved.getId(), "ACCOUNT", WELCOME_TITLE, WELCOME_IN_APP_MESSAGE, key, false);
                return;
            }
            notificationService.notifyEmployee(
                    saved.getId(), "ACCOUNT", WELCOME_TITLE, WELCOME_IN_APP_MESSAGE, key, true);
            Notification notification = notificationRepository
                    .findByEmployeeIdAndIdempotencyKey(saved.getId(), key)
                    .orElseThrow(() -> new IllegalStateException("Welcome notification missing"));
            NotificationDelivery delivery = deliveryRepository
                    .findByNotification_IdAndChannel(notification.getId(), NotificationChannel.EMAIL)
                    .orElseThrow(() -> new IllegalStateException("Welcome email delivery missing"));
            // Store the transient body only after this REQUIRES_NEW transaction commits.
            Runnable putBody = () -> transientBodyStore.put(
                    delivery.getId(), emailTemplates.welcome(saved, temporaryPassword));
            if (TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        putBody.run();
                    }
                });
            } else {
                putBody.run();
            }
        } catch (RuntimeException exception) {
            // Never log the exception message, the password, the body or any arguments.
            log.warn("Welcome email preparation failed for employee {}: {} at {}",
                    saved.getId(), exception.getClass().getName(), topFrames(exception));
        }
    }

    @Transactional(readOnly = true)
    public WelcomeEmailStatusResponse statusFor(Long employeeId) {
        String key = NotificationService.WELCOME_KEY_PREFIX + employeeId;
        Optional<Notification> notification = notificationRepository
                .findByEmployeeIdAndIdempotencyKey(employeeId, key);
        if (notification.isEmpty()) {
            return new WelcomeEmailStatusResponse("NOT_FOUND", null);
        }
        Optional<NotificationDelivery> delivery = deliveryRepository
                .findByNotification_IdAndChannel(notification.get().getId(), NotificationChannel.EMAIL);
        if (delivery.isEmpty()) {
            return new WelcomeEmailStatusResponse("NOT_SENT", null);
        }
        if (delivery.get().getStatus() == NotificationDeliveryStatus.FAILED) {
            return new WelcomeEmailStatusResponse("FAILED", WELCOME_EMAIL_FAILURE_MESSAGE);
        }
        return new WelcomeEmailStatusResponse(delivery.get().getStatus().name(), null);
    }

    private String topFrames(RuntimeException exception) {
        StackTraceElement[] frames = exception.getStackTrace();
        StringBuilder result = new StringBuilder();
        int count = Math.min(MAX_LOG_FRAMES, frames.length);
        for (int i = 0; i < count; i++) {
            if (i > 0) {
                result.append(" <- ");
            }
            StackTraceElement frame = frames[i];
            result.append(frame.getClassName())
                    .append('.')
                    .append(frame.getMethodName())
                    .append(':')
                    .append(frame.getLineNumber());
        }
        return result.toString();
    }
}
