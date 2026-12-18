package com.likers.ams.notification;

import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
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

        service.notifyEmployee(EMPLOYEE_ID, "LEAVE", "Leave scheduled", "Your leave is scheduled.",
                "LEAVE:89:SCHEDULED");

        verify(notificationRepository, never()).save(any(Notification.class));
        verify(deliveryRepository, never()).save(any(NotificationDelivery.class));
    }

    @Test
    void oneDeliveryRowIsCreatedPerChannel() {
        when(notificationRepository.save(any(Notification.class))).thenAnswer(invocation -> {
            Notification notification = invocation.getArgument(0);
            notification.setId(NOTIFICATION_ID);
            return notification;
        });

        service.notifyEmployee(EMPLOYEE_ID, "ATTENDANCE", "Missing sign-out", "Please review.",
                "MISSING_SIGN_OUT:42:2026-12-05");

        ArgumentCaptor<NotificationDelivery> deliveries = ArgumentCaptor.forClass(NotificationDelivery.class);
        verify(deliveryRepository, org.mockito.Mockito.times(2)).save(deliveries.capture());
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
    void aDisabledEmailPreferenceSuppressesTheEmailRowForNonCriticalTypes() {
        when(notificationRepository.save(any(Notification.class))).thenAnswer(invocation -> invocation.getArgument(0));
        NotificationPreference disabled = new NotificationPreference();
        disabled.setEnabled(false);
        when(preferenceRepository.findByEmployee_IdAndCategoryAndChannel(
                EMPLOYEE_ID, "TASK", NotificationChannel.EMAIL)).thenReturn(Optional.of(disabled));

        service.notifyEmployee(EMPLOYEE_ID, "TASK", "Task assigned", "New task.", "TASK_ASSIGNED:1");

        ArgumentCaptor<NotificationDelivery> deliveries = ArgumentCaptor.forClass(NotificationDelivery.class);
        verify(deliveryRepository).save(deliveries.capture());
        assertThat(deliveries.getValue().getChannel()).isEqualTo(NotificationChannel.IN_APP);
    }

    @Test
    void criticalEventTypesStayEnabledWhenTheirCategoryIsMuted() {
        when(notificationRepository.save(any(Notification.class))).thenAnswer(invocation -> invocation.getArgument(0));
        NotificationPreference disabled = new NotificationPreference();
        disabled.setEnabled(false);
        when(preferenceRepository.findByEmployee_IdAndCategoryAndChannel(
                EMPLOYEE_ID, "ATTENDANCE", NotificationChannel.EMAIL)).thenReturn(Optional.of(disabled));

        // Missing sign-out / break-over-limit / correction events share the critical ATTENDANCE category.
        service.notifyEmployee(EMPLOYEE_ID, "ATTENDANCE", "Missing sign-out", "Please review.",
                "MISSING_SIGN_OUT:42:2026-12-05");

        ArgumentCaptor<NotificationDelivery> deliveries = ArgumentCaptor.forClass(NotificationDelivery.class);
        verify(deliveryRepository, org.mockito.Mockito.times(2)).save(deliveries.capture());
        assertThat(deliveries.getAllValues())
                .extracting(NotificationDelivery::getChannel)
                .contains(NotificationChannel.EMAIL);
    }

    @Test
    void updatingAPreferenceCannotDisableACriticalCategory() {
        assertThatThrownBy(() -> service.updatePreference(
                EMPLOYEE_ID, "ATTENDANCE", NotificationChannel.EMAIL, false))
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
        notification.setCategory("LEAVE");
        notification.setTitle("Leave scheduled");
        notification.setMessage("Your leave is scheduled.");
        notification.setIdempotencyKey("LEAVE:89:SCHEDULED");
        notification.setCreatedAtUtc(LocalDateTime.ofInstant(NOW, ZoneOffset.UTC));
        return notification;
    }
}
