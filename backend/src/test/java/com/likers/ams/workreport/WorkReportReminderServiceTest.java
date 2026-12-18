package com.likers.ams.workreport;

import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.notification.NotificationService;
import com.likers.ams.settings.BusinessSettings;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WorkReportReminderServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-05T15:00:00Z"); // 20:30 IST

    @Mock private WorkReportRepository workReportRepository;
    @Mock private EmployeeAccountRepository employeeAccountRepository;
    @Mock private BusinessSettings businessSettings;
    @Mock private NotificationService notificationService;

    private WorkReportReminderService service;

    @BeforeEach
    void setUp() {
        service = new WorkReportReminderService(
                workReportRepository,
                employeeAccountRepository,
                businessSettings,
                notificationService,
                Clock.fixed(NOW, ZoneOffset.UTC),
                "Asia/Kolkata"
        );
    }

    @Test
    void runningTwiceUsesTheSameStableKeys() {
        EmployeeAccount employee = account(42L, EmployeeRole.EMPLOYEE);
        EmployeeAccount admin = account(7L, EmployeeRole.ADMIN);
        when(businessSettings.workReportReminderTime()).thenReturn(Optional.of(LocalTime.of(18, 0)));
        when(businessSettings.workReportDigestTime()).thenReturn(Optional.of(LocalTime.of(19, 0)));
        when(employeeAccountRepository.findByRoleAndActiveTrue(eq(EmployeeRole.EMPLOYEE), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(employee)));
        when(employeeAccountRepository.findByRoleAndActiveTrue(eq(EmployeeRole.ADMIN), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(admin)));
        when(workReportRepository.existsByEmployee_IdAndReportDateAndStatus(
                eq(42L), any(), eq(WorkReportStatus.SUBMITTED))).thenReturn(false);
        when(workReportRepository.countByReportDateAndStatus(any(), eq(WorkReportStatus.SUBMITTED)))
                .thenReturn(0L);

        service.remind();
        service.remind();

        ArgumentCaptor<String> keys = ArgumentCaptor.forClass(String.class);
        verify(notificationService, org.mockito.Mockito.times(4)).notifyEmployee(
                org.mockito.ArgumentMatchers.anyLong(),
                eq("REPORT"), any(), any(), keys.capture());
        assertThat(keys.getAllValues().stream().distinct().toList())
                .containsExactlyInAnyOrder(
                        "REPORT_DUE:42:2026-12-05",
                        "REPORT_DIGEST:2026-12-05"
                );
    }

    @Test
    void noReminderWhenTheTimeIsNotConfigured() {
        when(businessSettings.workReportReminderTime()).thenReturn(Optional.empty());

        service.remind();

        verifyNoInteractions(notificationService, workReportRepository);
    }

    @Test
    void adminsGetTheDigestNeverTheReminder() {
        EmployeeAccount admin = account(7L, EmployeeRole.ADMIN);
        when(businessSettings.workReportReminderTime()).thenReturn(Optional.of(LocalTime.of(18, 0)));
        when(businessSettings.workReportDigestTime()).thenReturn(Optional.empty());
        when(employeeAccountRepository.findByRoleAndActiveTrue(eq(EmployeeRole.EMPLOYEE), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(account(42L, EmployeeRole.EMPLOYEE))));
        when(workReportRepository.existsByEmployee_IdAndReportDateAndStatus(
                eq(42L), any(), eq(WorkReportStatus.SUBMITTED))).thenReturn(false);

        service.remind();

        verify(notificationService).notifyEmployee(
                eq(42L), eq("REPORT"), any(), any(), eq("REPORT_DUE:42:2026-12-05"));
        verify(notificationService, org.mockito.Mockito.never()).notifyEmployee(
                eq(admin.getId()), any(), any(), any(), any());
    }

    @Test
    void noDigestWhenItsTimeIsNotConfigured() {
        when(businessSettings.workReportReminderTime()).thenReturn(Optional.empty());
        when(businessSettings.workReportDigestTime()).thenReturn(Optional.empty());

        service.remind();

        verify(notificationService, org.mockito.Mockito.never()).notifyEmployee(
                org.mockito.ArgumentMatchers.anyLong(), any(), any(), any(),
                org.mockito.ArgumentMatchers.startsWith("REPORT_DIGEST"));
    }

    private EmployeeAccount account(Long id, EmployeeRole role) {
        EmployeeAccount account = new EmployeeAccount();
        account.setId(id);
        account.setRole(role);
        account.setActive(true);
        return account;
    }
}
