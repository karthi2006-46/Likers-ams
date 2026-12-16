package com.likers.ams.workreport;

import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.notification.NotificationService;
import com.likers.ams.settings.BusinessSettings;
import com.likers.ams.workreport.api.WorkReportSaveRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class WorkReportServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-05T15:00:00Z"); // 20:30 IST
    private static final Long EMPLOYEE_ID = 42L;
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 5);

    @Mock private WorkReportRepository workReportRepository;
    @Mock private EmployeeAccountRepository employeeAccountRepository;
    @Mock private BusinessSettings businessSettings;
    @Mock private NotificationService notificationService;
    @Mock private com.likers.ams.audit.AuditLogService auditLogService;

    private WorkReportService service;
    private EmployeeAccount employee;

    @BeforeEach
    void setUp() {
        service = new WorkReportService(
                workReportRepository,
                employeeAccountRepository,
                businessSettings,
                notificationService,
                auditLogService,
                Clock.fixed(NOW, ZoneOffset.UTC),
                "Asia/Kolkata"
        );
        employee = new EmployeeAccount();
        employee.setId(EMPLOYEE_ID);
        employee.setFirstName("Test");
        employee.setLastName("Employee");
    }

    @Test
    void todayReturnsAnEmptyDraftWhenNoReportExists() {
        when(workReportRepository.findByEmployee_IdAndReportDate(EMPLOYEE_ID, TODAY))
                .thenReturn(Optional.empty());

        var response = service.today(EMPLOYEE_ID);

        assertThat(response.id()).isNull();
        assertThat(response.reportDate()).isEqualTo(TODAY);
        assertThat(response.editable()).isTrue();
    }

    @Test
    void editingReusesTheSameDailyReport() {
        WorkReport existing = draft(5L);
        when(workReportRepository.findByEmployee_IdAndReportDate(EMPLOYEE_ID, TODAY))
                .thenReturn(Optional.of(existing));
        when(workReportRepository.saveAndFlush(existing)).thenReturn(existing);

        service.saveToday(EMPLOYEE_ID, new WorkReportSaveRequest("Summary", null, List.of()));

        verify(workReportRepository).saveAndFlush(existing);
        assertThat(existing.getSummary()).isEqualTo("Summary");
    }

    @Test
    void lockTimeBlocksEdits() {
        when(businessSettings.workReportLockTime()).thenReturn(Optional.of(LocalTime.of(18, 0)));
        when(workReportRepository.findByEmployee_IdAndReportDate(EMPLOYEE_ID, TODAY))
                .thenReturn(Optional.of(draft(5L)));

        assertThatThrownBy(() -> service.saveToday(
                EMPLOYEE_ID, new WorkReportSaveRequest("Late", null, List.of())))
                .isInstanceOf(WorkReportConflictException.class);
    }

    @Test
    void editsAreAllowedBeforeTheLockTime() {
        when(businessSettings.workReportLockTime()).thenReturn(Optional.of(LocalTime.of(23, 0)));
        WorkReport existing = draft(5L);
        when(workReportRepository.findByEmployee_IdAndReportDate(EMPLOYEE_ID, TODAY))
                .thenReturn(Optional.of(existing));
        when(workReportRepository.saveAndFlush(existing)).thenReturn(existing);

        service.saveToday(EMPLOYEE_ID, new WorkReportSaveRequest("On time", null, List.of()));

        assertThat(existing.getSummary()).isEqualTo("On time");
    }

    @Test
    void submitRequiresASummary() {
        when(workReportRepository.findByEmployee_IdAndReportDate(EMPLOYEE_ID, TODAY))
                .thenReturn(Optional.of(draft(5L)));

        assertThatThrownBy(() -> service.submitToday(EMPLOYEE_ID))
                .isInstanceOf(WorkReportValidationException.class);
    }

    @Test
    void submitMarksTheReportSubmittedAndNotifiesTheEmployee() {
        WorkReport existing = draft(5L);
        existing.setSummary("Finished the release notes");
        when(workReportRepository.findByEmployee_IdAndReportDate(EMPLOYEE_ID, TODAY))
                .thenReturn(Optional.of(existing));
        when(workReportRepository.saveAndFlush(existing)).thenReturn(existing);

        var response = service.submitToday(EMPLOYEE_ID);

        assertThat(response.status()).isEqualTo(WorkReportStatus.SUBMITTED);
        assertThat(response.editable()).isFalse();
        verify(notificationService).notifyEmployee(
                eq(EMPLOYEE_ID), eq("REPORT"), any(), any(), eq("WORK_REPORT_SUBMITTED:5"));
    }

    @Test
    void anItemCannotExceedOneDayOfMinutes() {
        WorkReport existing = draft(5L);
        when(workReportRepository.findByEmployee_IdAndReportDate(EMPLOYEE_ID, TODAY))
                .thenReturn(Optional.of(existing));
        when(workReportRepository.saveAndFlush(existing)).thenReturn(existing);

        service.saveToday(EMPLOYEE_ID, new WorkReportSaveRequest(
                "Summary",
                null,
                List.of(new WorkReportSaveRequest.WorkReportItemRequest("Task", "Project", 1440))
        ));

        assertThat(existing.getItems()).hasSize(1);
        assertThat(existing.getItems().get(0).getMinutesSpent()).isEqualTo(1440);
    }

    @Test
    void adminEditIsAuditedNotifiesTheEmployeeAndKeepsTheStatus() {
        WorkReport existing = draft(5L);
        existing.setSummary("Old summary");
        existing.setStatus(WorkReportStatus.SUBMITTED);
        when(workReportRepository.findByIdForUpdate(5L)).thenReturn(Optional.of(existing));
        when(workReportRepository.saveAndFlush(existing)).thenReturn(existing);

        var response = service.adminOverride(
                5L, new WorkReportSaveRequest("New summary", null, List.of()), 7L, "Employee asked");

        assertThat(existing.getSummary()).isEqualTo("New summary");
        assertThat(response.status()).isEqualTo(WorkReportStatus.SUBMITTED);
        verify(auditLogService).record(
                eq(7L), eq("WORK_REPORT_EDITED_BY_ADMIN"), eq("WORK_REPORT"), eq("5"),
                any(), any(), eq("Employee asked"));
        verify(notificationService).notifyEmployee(
                eq(EMPLOYEE_ID), eq("REPORT"), any(), any(),
                org.mockito.ArgumentMatchers.startsWith("WORK_REPORT_ADMIN_EDIT:5:"));
    }

    @Test
    void adminEditRequiresAReason() {
        assertThatThrownBy(() -> service.adminOverride(
                5L, new WorkReportSaveRequest("x", null, List.of()), 7L, " "))
                .isInstanceOf(WorkReportValidationException.class);
    }

    private WorkReport draft(Long id) {
        WorkReport report = new WorkReport();
        report.setId(id);
        report.setEmployee(employee);
        report.setReportDate(TODAY);
        report.setStatus(WorkReportStatus.DRAFT);
        report.setItems(new ArrayList<>());
        report.setCreatedAtUtc(LocalDateTime.ofInstant(NOW, ZoneOffset.UTC));
        report.setUpdatedAtUtc(LocalDateTime.ofInstant(NOW, ZoneOffset.UTC));
        return report;
    }
}
