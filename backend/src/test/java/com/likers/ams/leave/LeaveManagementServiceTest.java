package com.likers.ams.leave;

import com.likers.ams.audit.AuditLogService;
import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.leave.api.ScheduledLeaveRequest;
import com.likers.ams.leave.api.ScheduledLeaveUpdateRequest;
import com.likers.ams.notification.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LeaveManagementServiceTest {
    private static final Long ADMIN_ID = 7L;
    private static final Long EMPLOYEE_ID = 42L;
    private static final Long LEAVE_TYPE_ID = 13L;
    private static final Long LEAVE_ID = 89L;
    private static final Instant NOW = Instant.parse("2026-12-05T10:00:00Z");

    @Mock
    private ScheduledLeaveRepository scheduledLeaveRepository;
    @Mock
    private LeaveTypeRepository leaveTypeRepository;
    @Mock
    private EmployeeAccountRepository employeeAccountRepository;
    @Mock
    private AuditLogService auditLogService;
    @Mock
    private NotificationService notificationService;

    private LeaveManagementService service;

    @BeforeEach
    void setUp() {
        service = new LeaveManagementService(
                scheduledLeaveRepository,
                leaveTypeRepository,
                employeeAccountRepository,
                auditLogService,
                notificationService,
                Clock.fixed(NOW, ZoneOffset.UTC)
        );
    }

    @Test
    void schedulesLeaveAfterLockingEmployeeAndAuditsAndNotifiesEmployee() {
        EmployeeAccount employee = employee(EMPLOYEE_ID, EmployeeRole.EMPLOYEE);
        LeaveType leaveType = leaveType(LEAVE_TYPE_ID, true);
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(leaveTypeRepository.findById(LEAVE_TYPE_ID)).thenReturn(Optional.of(leaveType));
        when(scheduledLeaveRepository.existsScheduledOverlap(
                EMPLOYEE_ID, LocalDate.parse("2026-12-10"), LocalDate.parse("2026-12-12"), null
        )).thenReturn(false);
        when(scheduledLeaveRepository.save(any(ScheduledLeave.class))).thenAnswer(invocation -> {
            ScheduledLeave leave = invocation.getArgument(0);
            leave.setId(LEAVE_ID);
            return leave;
        });

        var response = service.schedule(request(), ADMIN_ID);

        assertThat(response.id()).isEqualTo(LEAVE_ID);
        assertThat(response.employeeId()).isEqualTo(EMPLOYEE_ID);
        assertThat(response.status()).isEqualTo(ScheduledLeaveStatus.SCHEDULED);
        InOrder lockOrder = inOrder(employeeAccountRepository, scheduledLeaveRepository);
        lockOrder.verify(employeeAccountRepository).findByIdForUpdate(EMPLOYEE_ID);
        lockOrder.verify(scheduledLeaveRepository).existsScheduledOverlap(
                EMPLOYEE_ID, LocalDate.parse("2026-12-10"), LocalDate.parse("2026-12-12"), null
        );
        verify(auditLogService).record(
                eq(ADMIN_ID),
                eq("LEAVE_SCHEDULED"),
                eq("SCHEDULED_LEAVE"),
                eq(LEAVE_ID.toString()),
                eq(null),
                any()
        );
        verify(notificationService).notifyEmployee(
                eq(EMPLOYEE_ID),
                eq("LEAVE_SCHEDULED"),
                any(),
                any(),
                eq("LEAVE:" + LEAVE_ID + ":SCHEDULED")
        );
    }

    @Test
    void rejectsOverlappingScheduledLeaveWithoutSaving() {
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID))
                .thenReturn(Optional.of(employee(EMPLOYEE_ID, EmployeeRole.EMPLOYEE)));
        when(leaveTypeRepository.findById(LEAVE_TYPE_ID))
                .thenReturn(Optional.of(leaveType(LEAVE_TYPE_ID, true)));
        when(scheduledLeaveRepository.existsScheduledOverlap(
                EMPLOYEE_ID, LocalDate.parse("2026-12-10"), LocalDate.parse("2026-12-12"), null
        )).thenReturn(true);

        assertThatThrownBy(() -> service.schedule(request(), ADMIN_ID))
                .isInstanceOf(LeaveConflictException.class)
                .hasMessageContaining("overlap");

        verify(scheduledLeaveRepository, never()).save(any(ScheduledLeave.class));
        verify(notificationService, never()).notifyEmployee(any(), any(), any(), any(), any());
    }

    @Test
    void doesNotScheduleUsingAnInactiveLeaveType() {
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID))
                .thenReturn(Optional.of(employee(EMPLOYEE_ID, EmployeeRole.EMPLOYEE)));
        when(leaveTypeRepository.findById(LEAVE_TYPE_ID))
                .thenReturn(Optional.of(leaveType(LEAVE_TYPE_ID, false)));

        assertThatThrownBy(() -> service.schedule(request(), ADMIN_ID))
                .isInstanceOf(LeaveValidationException.class)
                .hasMessageContaining("unavailable");

        verify(scheduledLeaveRepository, never()).existsScheduledOverlap(any(), any(), any(), any());
        verify(scheduledLeaveRepository, never()).save(any(ScheduledLeave.class));
    }

    @Test
    void updatesScheduledLeaveAndPreservesBeforeAndAfterAuditValues() {
        ScheduledLeave existing = scheduledLeave();
        when(scheduledLeaveRepository.findByIdForUpdate(LEAVE_ID)).thenReturn(Optional.of(existing));
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID))
                .thenReturn(Optional.of(employee(EMPLOYEE_ID, EmployeeRole.EMPLOYEE)));
        when(leaveTypeRepository.findById(LEAVE_TYPE_ID))
                .thenReturn(Optional.of(leaveType(LEAVE_TYPE_ID, true)));
        when(scheduledLeaveRepository.existsScheduledOverlap(
                EMPLOYEE_ID, LocalDate.parse("2026-12-11"), LocalDate.parse("2026-12-13"), LEAVE_ID
        )).thenReturn(false);
        when(scheduledLeaveRepository.save(any(ScheduledLeave.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.update(
                LEAVE_ID,
                new ScheduledLeaveUpdateRequest(
                        LEAVE_TYPE_ID,
                        LocalDate.parse("2026-12-11"),
                        LocalDate.parse("2026-12-13"),
                        "Updated note"
                ),
                ADMIN_ID
        );

        assertThat(response.startsOn()).isEqualTo(LocalDate.parse("2026-12-11"));
        assertThat(response.reason()).isEqualTo("Updated note");
        verify(auditLogService).record(
                eq(ADMIN_ID),
                eq("LEAVE_UPDATED"),
                eq("SCHEDULED_LEAVE"),
                eq(LEAVE_ID.toString()),
                org.mockito.ArgumentMatchers.argThat(values -> "2026-12-10".equals(values.get("startsOn"))),
                org.mockito.ArgumentMatchers.argThat(values -> "2026-12-11".equals(values.get("startsOn")))
        );
        verify(notificationService).notifyEmployee(
                eq(EMPLOYEE_ID), eq("LEAVE_UPDATED"), any(), any(),
                eq("LEAVE:" + LEAVE_ID + ":UPDATED:" + LocalDateTime.ofInstant(NOW, ZoneOffset.UTC))
        );
    }

    @Test
    void cancellationIsAuditedAndNotifiesEmployeeWithReason() {
        ScheduledLeave existing = scheduledLeave();
        when(scheduledLeaveRepository.findByIdForUpdate(LEAVE_ID)).thenReturn(Optional.of(existing));
        when(employeeAccountRepository.getReferenceById(ADMIN_ID))
                .thenReturn(employee(ADMIN_ID, EmployeeRole.ADMIN));
        when(scheduledLeaveRepository.save(any(ScheduledLeave.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        var response = service.cancel(LEAVE_ID, "Team coverage changed", ADMIN_ID);

        assertThat(response.status()).isEqualTo(ScheduledLeaveStatus.CANCELLED);
        assertThat(response.cancellationReason()).isEqualTo("Team coverage changed");
        verify(auditLogService).record(
                eq(ADMIN_ID),
                eq("LEAVE_CANCELLED"),
                eq("SCHEDULED_LEAVE"),
                eq(LEAVE_ID.toString()),
                any(),
                org.mockito.ArgumentMatchers.argThat(values ->
                        "CANCELLED".equals(values.get("status"))
                                && "Team coverage changed".equals(values.get("cancellationReason")))
        );
        verify(notificationService).notifyEmployee(
                eq(EMPLOYEE_ID), eq("LEAVE_CANCELLED"), any(),
                org.mockito.ArgumentMatchers.argThat(message -> message.contains("Team coverage changed")),
                eq("LEAVE:" + LEAVE_ID + ":CANCELLED")
        );
    }

    @Test
    void repeatedCancellationDoesNotCreateAnotherAuditOrNotification() {
        ScheduledLeave cancelled = scheduledLeave();
        cancelled.setStatus(ScheduledLeaveStatus.CANCELLED);
        cancelled.setCancellationReason("Already cancelled");
        when(scheduledLeaveRepository.findByIdForUpdate(LEAVE_ID)).thenReturn(Optional.of(cancelled));

        var response = service.cancel(LEAVE_ID, "Ignored retry", ADMIN_ID);

        assertThat(response.status()).isEqualTo(ScheduledLeaveStatus.CANCELLED);
        verify(scheduledLeaveRepository, never()).save(any(ScheduledLeave.class));
        verify(auditLogService, never()).record(any(), any(), any(), any(), any(), any());
        verify(notificationService, never()).notifyEmployee(any(), any(), any(), any(), any());
    }

    private ScheduledLeaveRequest request() {
        return new ScheduledLeaveRequest(
                EMPLOYEE_ID,
                LEAVE_TYPE_ID,
                LocalDate.parse("2026-12-10"),
                LocalDate.parse("2026-12-12"),
                "Planned family leave"
        );
    }

    private EmployeeAccount employee(Long id, EmployeeRole role) {
        EmployeeAccount account = new EmployeeAccount();
        account.setId(id);
        account.setRole(role);
        account.setActive(true);
        account.setFirstName("Test");
        account.setLastName("Employee");
        return account;
    }

    private LeaveType leaveType(Long id, boolean active) {
        LeaveType type = new LeaveType();
        type.setId(id);
        type.setName("Personal leave");
        type.setPayTreatment(LeavePayTreatment.PAID);
        type.setActive(active);
        return type;
    }

    private ScheduledLeave scheduledLeave() {
        ScheduledLeave leave = new ScheduledLeave();
        leave.setId(LEAVE_ID);
        leave.setEmployee(employee(EMPLOYEE_ID, EmployeeRole.EMPLOYEE));
        leave.setLeaveType(leaveType(LEAVE_TYPE_ID, true));
        leave.setStartsOn(LocalDate.parse("2026-12-10"));
        leave.setEndsOn(LocalDate.parse("2026-12-12"));
        leave.setReason("Planned family leave");
        leave.setStatus(ScheduledLeaveStatus.SCHEDULED);
        leave.setCreatedAtUtc(LocalDateTime.ofInstant(NOW, ZoneOffset.UTC));
        leave.setUpdatedAtUtc(LocalDateTime.ofInstant(NOW, ZoneOffset.UTC));
        return leave;
    }
}
