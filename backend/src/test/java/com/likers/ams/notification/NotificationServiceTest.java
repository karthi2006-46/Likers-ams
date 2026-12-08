package com.likers.ams.notification;

import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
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

    private NotificationService service;

    @BeforeEach
    void setUp() {
        service = new NotificationService(
                notificationRepository,
                employeeAccountRepository,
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
