package com.likers.ams.notification;

import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.notification.api.NotificationPreferenceResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {
    private static final Long EMPLOYEE_ID = 42L;
    private static final Long NOTIFICATION_ID = 12L;
    private static final Instant NOW = Instant.parse("2026-12-05T10:00:00Z");

    @Mock
    private NotificationRepository notificationRepository;
    @Mock
    private EmployeeAccountRepository employeeAccountRepository;
    @Mock
    private NotificationDeliveryRepository deliveryRepository;
    @Mock
    private NotificationPreferenceRepository preferenceRepository;

    private NotificationService service;

    /** Every non-welcome notification type produced in the application. */
    private static Stream<org.junit.jupiter.params.provider.Arguments> inAppOnlyTypes() {
        return Stream.of(
                org.junit.jupiter.params.provider.Arguments.of("ATTENDANCE", "ATTENDANCE_AUTO_CLOSE:42:2026-12-05"),
                org.junit.jupiter.params.provider.Arguments.of("ATTENDANCE", "CORRECTION_SUBMITTED:1"),
                org.junit.jupiter.params.provider.Arguments.of("ATTENDANCE", "CORRECTION_REJECTED:1"),
                org.junit.jupiter.params.provider.Arguments.of("ATTENDANCE", "CORRECTION_APPROVED:1"),
                org.junit.jupiter.params.provider.Arguments.of("ATTENDANCE", "MISSING_SIGN_OUT:42:2026-12-05"),
                org.junit.jupiter.params.provider.Arguments.of("ATTENDANCE", "UNFINISHED_BREAK:42:2026-12-05"),
                org.junit.jupiter.params.provider.Arguments.of("ATTENDANCE", "ATTENDANCE_LATE:42:2026-12-05"),
                org.junit.jupiter.params.provider.Arguments.of("ATTENDANCE", "ATTENDANCE_CHANGED:701:1"),
                org.junit.jupiter.params.provider.Arguments.of("ATTENDANCE", "BREAK_OVER_LIMIT:42:2026-12-05"),
                org.junit.jupiter.params.provider.Arguments.of("ATTENDANCE", "LATE_STREAK:42:2026-12-05"),
                org.junit.jupiter.params.provider.Arguments.of("ACCOUNT", "ACCOUNT_LOCKED:42:1"),
                org.junit.jupiter.params.provider.Arguments.of("ACCOUNT", "PASSWORD_CHANGED:42:1"),
                org.junit.jupiter.params.provider.Arguments.of("LEAVE_SCHEDULED", "LEAVE:89:SCHEDULED"),
                org.junit.jupiter.params.provider.Arguments.of("LEAVE_UPDATED", "LEAVE:89:UPDATED:1"),
                org.junit.jupiter.params.provider.Arguments.of("LEAVE_CANCELLED", "LEAVE:89:CANCELLED"),
                org.junit.jupiter.params.provider.Arguments.of("TASK", "TASK_EXTENSION_REQUESTED:1"),
                org.junit.jupiter.params.provider.Arguments.of("TASK", "TASK_EXTENSION_APPROVED:1"),
                org.junit.jupiter.params.provider.Arguments.of("TASK", "TASK_EXTENSION_REJECTED:1"),
                org.junit.jupiter.params.provider.Arguments.of("TASK", "TASK_COMPLETED:3")
        );
    }

    @BeforeEach
    void setUp() {
        service = new NotificationService(
                notificationRepository,
                employeeAccountRepository,
                deliveryRepository,
                preferenceRepository,
                Clock.fixed(NOW, ZoneOffset.UTC)
        );
    }

    @Test
    void notificationDeliveryIsIdempotentByEmployeeAndKey() {
        when(notificationRepository.existsByEmployeeIdAndIdempotencyKey(EMPLOYEE_ID, "LEAVE:89:SCHEDULED"))
                .thenReturn(true);

        service.notifyEmployee(EMPLOYEE_ID, "LEAVE_SCHEDULED", "Leave scheduled", "Your leave is scheduled.",
                "LEAVE:89:SCHEDULED");

        verify(notificationRepository, never()).save(any(Notification.class));
        verify(deliveryRepository, never()).save(any(NotificationDelivery.class));
    }

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.MethodSource("inAppOnlyTypes")
    void everyNonWelcomeNotificationCreatesInAppDeliveryOnly(String category, String key) {
        when(notificationRepository.save(any(Notification.class))).thenAnswer(invocation -> {
            Notification notification = invocation.getArgument(0);
            notification.setId(NOTIFICATION_ID);
            return notification;
        });

        // Even if a caller explicitly asks for email, only the welcome key is allowed.
        service.notifyEmployee(EMPLOYEE_ID, category, "Title", "Message", key, true);

        ArgumentCaptor<NotificationDelivery> deliveries = ArgumentCaptor.forClass(NotificationDelivery.class);
        verify(deliveryRepository).save(deliveries.capture());
        assertThat(deliveries.getValue().getChannel()).isEqualTo(NotificationChannel.IN_APP);
        assertThat(deliveries.getValue().getStatus()).isEqualTo(NotificationDeliveryStatus.SENT);
    }

    @Test
    void welcomeFlowCreatesBothInAppAndPendingEmailDeliveries() {
        when(notificationRepository.save(any(Notification.class))).thenAnswer(invocation -> {
            Notification notification = invocation.getArgument(0);
            notification.setId(NOTIFICATION_ID);
            return notification;
        });

        service.notifyEmployee(EMPLOYEE_ID, "ACCOUNT", "Welcome to Likers AMS",
                "Your account is ready.", "WELCOME:42", true);

        ArgumentCaptor<NotificationDelivery> deliveries = ArgumentCaptor.forClass(NotificationDelivery.class);
        verify(deliveryRepository, times(2)).save(deliveries.capture());
        assertThat(deliveries.getAllValues())
                .extracting(NotificationDelivery::getChannel)
                .containsExactlyInAnyOrder(NotificationChannel.IN_APP, NotificationChannel.EMAIL);
        assertThat(deliveries.getAllValues().stream()
                .filter(delivery -> delivery.getChannel() == NotificationChannel.IN_APP)
                .findFirst().orElseThrow().getStatus())
                .isEqualTo(NotificationDeliveryStatus.SENT);
        assertThat(deliveries.getAllValues().stream()
                .filter(delivery -> delivery.getChannel() == NotificationChannel.EMAIL)
                .findFirst().orElseThrow().getStatus())
                .isEqualTo(NotificationDeliveryStatus.PENDING);
    }

    @Test
    void defaultNotifyEmployeeNeverCreatesAnEmailDelivery() {
        when(notificationRepository.save(any(Notification.class))).thenAnswer(invocation -> {
            Notification notification = invocation.getArgument(0);
            notification.setId(NOTIFICATION_ID);
            return notification;
        });

        service.notifyEmployee(EMPLOYEE_ID, "ACCOUNT", "Password changed",
                "Your password was changed.", "PASSWORD_CHANGED:42:1");

        ArgumentCaptor<NotificationDelivery> deliveries = ArgumentCaptor.forClass(NotificationDelivery.class);
        verify(deliveryRepository).save(deliveries.capture());
        assertThat(deliveries.getValue().getChannel()).isEqualTo(NotificationChannel.IN_APP);
    }

    @Test
    void preferencesExposeInAppChannelOnlyAndReadExistingRows() {
        NotificationPreference stored = new NotificationPreference();
        stored.setEnabled(false);
        org.mockito.Mockito.lenient().when(preferenceRepository.findByEmployee_IdAndCategoryAndChannel(
                EMPLOYEE_ID, "TASK", NotificationChannel.IN_APP)).thenReturn(Optional.of(stored));

        List<NotificationPreferenceResponse> preferences = service.preferences(EMPLOYEE_ID);

        assertThat(preferences).hasSize(NotificationService.KNOWN_CATEGORIES.size());
        assertThat(preferences)
                .allSatisfy(preference -> assertThat(preference.channel()).isEqualTo(NotificationChannel.IN_APP));
        assertThat(preferences.stream().filter(preference -> "TASK".equals(preference.category()))
                .findFirst().orElseThrow().enabled()).isFalse();
    }

    @Test
    void emailPreferenceIsRejected() {
        assertThatThrownBy(() -> service.updatePreference(
                EMPLOYEE_ID, "TASK", NotificationChannel.EMAIL, false))
                .isInstanceOf(NotificationPreferenceException.class)
                .hasMessageContaining("Only in-app");
        verify(preferenceRepository, never()).save(any());
    }

    @Test
    void updatingAPreferenceCannotDisableACriticalCategory() {
        assertThatThrownBy(() -> service.updatePreference(
                EMPLOYEE_ID, "ATTENDANCE", NotificationChannel.IN_APP, false))
                .isInstanceOf(NotificationPreferenceException.class)
                .hasMessageContaining("Critical");
    }

    @Test
    void unreadCountAndMarkAllReadAreScopedToTheEmployee() {
        when(notificationRepository.countByEmployeeIdAndReadAtUtcIsNull(EMPLOYEE_ID)).thenReturn(3L);
        when(notificationRepository.markAllRead(any(), any())).thenReturn(3);

        assertThat(service.unreadCount(EMPLOYEE_ID)).isEqualTo(3L);
        assertThat(service.markAllRead(EMPLOYEE_ID)).isEqualTo(3);
        verify(notificationRepository).markAllRead(
                EMPLOYEE_ID, LocalDateTime.ofInstant(NOW, ZoneOffset.UTC));
    }

    @Test
    void marksOnlyAnOwnedNotificationRead() {
        Notification notification = notification();
        when(notificationRepository.findByIdAndEmployeeId(NOTIFICATION_ID, EMPLOYEE_ID))
                .thenReturn(Optional.of(notification));

        var response = service.markRead(EMPLOYEE_ID, NOTIFICATION_ID);

        assertThat(response.readAtUtc()).isEqualTo(LocalDateTime.ofInstant(NOW, ZoneOffset.UTC));
        verify(notificationRepository).findByIdAndEmployeeId(NOTIFICATION_ID, EMPLOYEE_ID);
    }

    @Test
    void doesNotRevealNotificationOwnedByAnotherEmployee() {
        when(notificationRepository.findByIdAndEmployeeId(NOTIFICATION_ID, EMPLOYEE_ID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.markRead(EMPLOYEE_ID, NOTIFICATION_ID))
                .isInstanceOf(NotificationNotFoundException.class);
    }

    private Notification notification() {
        EmployeeAccount employee = new EmployeeAccount();
        employee.setId(EMPLOYEE_ID);
        Notification notification = new Notification();
        notification.setId(NOTIFICATION_ID);
        notification.setEmployee(employee);
        notification.setCategory("LEAVE_SCHEDULED");
        notification.setTitle("Leave scheduled");
        notification.setMessage("Your leave is scheduled.");
        notification.setIdempotencyKey("LEAVE:89:SCHEDULED");
        notification.setCreatedAtUtc(LocalDateTime.ofInstant(NOW, ZoneOffset.UTC));
        return notification;
    }
}
