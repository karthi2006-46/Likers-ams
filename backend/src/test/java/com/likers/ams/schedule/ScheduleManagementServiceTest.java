package com.likers.ams.schedule;

import com.likers.ams.audit.AuditLogService;
import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.schedule.api.ScheduleDefinitionRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ScheduleManagementServiceTest {
    private static final Long ADMIN_ID = 7L;
    private static final Long EMPLOYEE_ID = 42L;
    private static final Long SCHEDULE_ID = 19L;
    private static final Instant NOW = Instant.parse("2026-12-05T10:00:00Z");

    @Mock
    private ScheduleRepository scheduleRepository;
    @Mock
    private ScheduleAssignmentRepository assignmentRepository;
    @Mock
    private EmployeeAccountRepository employeeAccountRepository;
    @Mock
    private AuditLogService auditLogService;

    private ScheduleManagementService service;

    @BeforeEach
    void setUp() {
        service = new ScheduleManagementService(
                scheduleRepository,
                assignmentRepository,
                employeeAccountRepository,
                auditLogService,
                Clock.fixed(NOW, ZoneOffset.UTC),
                "Asia/Kolkata"
        );
    }

    @Test
    void createsAndAuditsAValidFixedSchedule() {
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(invocation -> {
            Schedule schedule = invocation.getArgument(0);
            schedule.setId(SCHEDULE_ID);
            return schedule;
        });

        var response = service.create(fixedScheduleRequest(), ADMIN_ID);

        assertThat(response.id()).isEqualTo(SCHEDULE_ID);
        assertThat(response.name()).isEqualTo("Weekday shift");
        assertThat(response.workingDays()).containsExactly(1, 2, 3, 4, 5);
        assertThat(response.gracePeriodMinutes()).isNull();
        ArgumentCaptor<Schedule> scheduleCaptor = ArgumentCaptor.forClass(Schedule.class);
        verify(scheduleRepository).save(scheduleCaptor.capture());
        assertThat(scheduleCaptor.getValue().getCreatedAtUtc())
                .isEqualTo(LocalDateTime.ofInstant(NOW, ZoneOffset.UTC));
        verify(auditLogService).record(
                eq(ADMIN_ID),
                eq("SCHEDULE_CREATED"),
                eq("SCHEDULE"),
                eq(SCHEDULE_ID.toString()),
                eq(null),
                org.mockito.ArgumentMatchers.argThat(values ->
                        values.containsKey("workingDays") && !values.containsKey("password"))
        );
    }

    @Test
    void rejectsFixedSchedulesWhoseEndTimeDoesNotFollowStartTime() {
        ScheduleDefinitionRequest request = new ScheduleDefinitionRequest(
                "Invalid shift",
                ScheduleType.FIXED,
                LocalTime.of(17, 0),
                LocalTime.of(9, 0),
                null,
                null,
                null,
                null,
                null,
                Set.of(1, 2, 3, 4, 5)
        );

        assertThatThrownBy(() -> service.create(request, ADMIN_ID))
                .isInstanceOf(ScheduleValidationException.class)
                .hasMessageContaining("start and end times");

        verify(scheduleRepository, never()).save(any(Schedule.class));
    }

    @Test
    void createsFlexibleScheduleWithExplicitRequiredMinutesAndGracePeriod() {
        ScheduleDefinitionRequest request = new ScheduleDefinitionRequest(
                "Flexible day",
                ScheduleType.FLEXIBLE_DAILY,
                null,
                null,
                480,
                LocalTime.of(7, 0),
                LocalTime.of(11, 0),
                10,
                null,
                Set.of(1, 2, 3, 4, 5)
        );
        when(scheduleRepository.save(any(Schedule.class))).thenAnswer(invocation -> {
            Schedule schedule = invocation.getArgument(0);
            schedule.setId(SCHEDULE_ID);
            return schedule;
        });

        var response = service.create(request, ADMIN_ID);

        assertThat(response.scheduleType()).isEqualTo(ScheduleType.FLEXIBLE_DAILY);
        assertThat(response.requiredMinutes()).isEqualTo(480);
        assertThat(response.gracePeriodMinutes()).isEqualTo(10);
        assertThat(response.fixedStartTime()).isNull();
    }

    @Test
    void rejectsOverlappingEmployeeAssignmentsWhileHoldingTheEmployeeLock() {
        EmployeeAccount employee = employee(EMPLOYEE_ID, EmployeeRole.EMPLOYEE);
        Schedule schedule = schedule(SCHEDULE_ID);
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(scheduleRepository.findByIdForUpdate(SCHEDULE_ID)).thenReturn(Optional.of(schedule));
        when(assignmentRepository.findOverlappingAssignments(
                EMPLOYEE_ID,
                LocalDate.parse("2027-01-01"),
                LocalDate.parse("2027-06-30"),
                null
        )).thenReturn(List.of(new ScheduleAssignment()));

        assertThatThrownBy(() -> service.assign(
                SCHEDULE_ID,
                EMPLOYEE_ID,
                LocalDate.parse("2027-01-01"),
                LocalDate.parse("2027-06-30"),
                ADMIN_ID
        ))
                .isInstanceOf(ScheduleConflictException.class)
                .hasMessageContaining("already has a schedule");

        verify(employeeAccountRepository).findByIdForUpdate(EMPLOYEE_ID);
        verify(assignmentRepository, never()).save(any(ScheduleAssignment.class));
        verify(auditLogService, never()).record(any(), any(), any(), any(), any(), any());
    }

    @Test
    void rejectsInactiveEmployeesAsAConflictInsteadOfTreatingThemAsMissing() {
        EmployeeAccount employee = employee(EMPLOYEE_ID, EmployeeRole.EMPLOYEE);
        employee.setActive(false);
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(employee));

        assertThatThrownBy(() -> service.assign(
                SCHEDULE_ID,
                EMPLOYEE_ID,
                LocalDate.parse("2027-01-01"),
                null,
                ADMIN_ID
        ))
                .isInstanceOf(ScheduleConflictException.class)
                .hasMessageContaining("inactive");

        verify(scheduleRepository, never()).findByIdForUpdate(any());
        verify(assignmentRepository, never()).save(any(ScheduleAssignment.class));
    }

    @Test
    void closesAnOpenAssignmentOnceAndAuditsTheEffectiveDateChange() {
        EmployeeAccount employee = employee(EMPLOYEE_ID, EmployeeRole.EMPLOYEE);
        Schedule schedule = schedule(SCHEDULE_ID);
        ScheduleAssignment assignment = new ScheduleAssignment();
        assignment.setId(64L);
        assignment.setEmployee(employee);
        assignment.setSchedule(schedule);
        assignment.setEffectiveFrom(LocalDate.parse("2026-01-01"));
        when(assignmentRepository.findById(64L)).thenReturn(Optional.of(assignment));
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(assignmentRepository.findByIdForUpdate(64L)).thenReturn(Optional.of(assignment));
        when(assignmentRepository.findOverlappingAssignments(
                EMPLOYEE_ID,
                LocalDate.parse("2026-01-01"),
                LocalDate.parse("2026-12-05"),
                64L
        )).thenReturn(List.of());
        when(assignmentRepository.save(assignment)).thenReturn(assignment);

        var response = service.closeAssignment(64L, LocalDate.parse("2026-12-05"), ADMIN_ID);

        assertThat(response.effectiveTo()).isEqualTo(LocalDate.parse("2026-12-05"));
        verify(auditLogService).record(
                eq(ADMIN_ID),
                eq("SCHEDULE_ASSIGNMENT_CLOSED"),
                eq("SCHEDULE_ASSIGNMENT"),
                eq("64"),
                org.mockito.ArgumentMatchers.argThat(values -> values.get("effectiveTo") == null),
                org.mockito.ArgumentMatchers.argThat(values ->
                        LocalDate.parse("2026-12-05").equals(values.get("effectiveTo")))
        );
    }

    @Test
    void rejectsClosingAnAssignmentBeforeTheConfiguredCompanyLocalDate() {
        EmployeeAccount employee = employee(EMPLOYEE_ID, EmployeeRole.EMPLOYEE);
        ScheduleAssignment assignment = new ScheduleAssignment();
        assignment.setId(64L);
        assignment.setEmployee(employee);
        assignment.setSchedule(schedule(SCHEDULE_ID));
        assignment.setEffectiveFrom(LocalDate.parse("2026-01-01"));
        when(assignmentRepository.findById(64L)).thenReturn(Optional.of(assignment));
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(assignmentRepository.findByIdForUpdate(64L)).thenReturn(Optional.of(assignment));

        assertThatThrownBy(() -> service.closeAssignment(64L, LocalDate.parse("2026-12-04"), ADMIN_ID))
                .isInstanceOf(ScheduleConflictException.class)
                .hasMessageContaining("before today");

        verify(assignmentRepository, never()).save(any(ScheduleAssignment.class));
        verify(auditLogService, never()).record(any(), any(), any(), any(), any(), any());
    }

    @Test
    void refusesToCloseAnAssignmentWhenCompanyTimezoneIsUnconfigured() {
        ScheduleManagementService unconfiguredService = new ScheduleManagementService(
                scheduleRepository,
                assignmentRepository,
                employeeAccountRepository,
                auditLogService,
                Clock.fixed(NOW, ZoneOffset.UTC),
                ""
        );
        EmployeeAccount employee = employee(EMPLOYEE_ID, EmployeeRole.EMPLOYEE);
        ScheduleAssignment assignment = new ScheduleAssignment();
        assignment.setId(64L);
        assignment.setEmployee(employee);
        assignment.setSchedule(schedule(SCHEDULE_ID));
        assignment.setEffectiveFrom(LocalDate.parse("2026-01-01"));
        when(assignmentRepository.findById(64L)).thenReturn(Optional.of(assignment));
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(assignmentRepository.findByIdForUpdate(64L)).thenReturn(Optional.of(assignment));

        assertThatThrownBy(() ->
                unconfiguredService.closeAssignment(64L, LocalDate.parse("2027-01-01"), ADMIN_ID))
                .isInstanceOf(ScheduleConfigurationException.class);

        verify(assignmentRepository, never()).save(any(ScheduleAssignment.class));
        verify(auditLogService, never()).record(any(), any(), any(), any(), any(), any());
    }

    @Test
    void resolvesTheScheduleByTheRequestedWorkdayWithoutChangingHistoricalAssignments() {
        Schedule previous = schedule(51L);
        previous.setName("Previous schedule");
        Schedule future = schedule(52L);
        future.setName("Future schedule");
        ScheduleAssignment previousAssignment = new ScheduleAssignment();
        previousAssignment.setSchedule(previous);
        ScheduleAssignment futureAssignment = new ScheduleAssignment();
        futureAssignment.setSchedule(future);
        when(assignmentRepository.findEffectiveAssignment(
                EMPLOYEE_ID,
                LocalDate.parse("2027-06-30")
        )).thenReturn(Optional.of(previousAssignment));
        when(assignmentRepository.findEffectiveAssignment(
                EMPLOYEE_ID,
                LocalDate.parse("2027-07-01")
        )).thenReturn(Optional.of(futureAssignment));

        var historicalSchedule = service.resolveForEmployeeWorkday(
                EMPLOYEE_ID,
                LocalDate.parse("2027-06-30")
        );
        var futureSchedule = service.resolveForEmployeeWorkday(
                EMPLOYEE_ID,
                LocalDate.parse("2027-07-01")
        );

        assertThat(historicalSchedule).get().extracting("name").isEqualTo("Previous schedule");
        assertThat(futureSchedule).get().extracting("name").isEqualTo("Future schedule");
    }

    @Test
    void deletePhysicallyRemovesAnUnassignedScheduleAndAuditsIt() {
        Schedule schedule = schedule(SCHEDULE_ID);
        when(scheduleRepository.findByIdForUpdate(SCHEDULE_ID)).thenReturn(Optional.of(schedule));
        when(assignmentRepository.countActiveAssignments(SCHEDULE_ID, LocalDate.parse("2026-12-05")))
                .thenReturn(0L);
        when(assignmentRepository.existsBySchedule_Id(SCHEDULE_ID)).thenReturn(false);

        service.delete(SCHEDULE_ID, ADMIN_ID);

        assertThat(schedule.getWorkingDays()).isEmpty();
        verify(scheduleRepository).delete(schedule);
        verify(scheduleRepository, never()).save(any(Schedule.class));
        verify(auditLogService).record(
                eq(ADMIN_ID), eq("SCHEDULE_DELETED"), eq("SCHEDULE"), eq(SCHEDULE_ID.toString()),
                org.mockito.ArgumentMatchers.argThat(values -> values.containsKey("workingDays")),
                org.mockito.ArgumentMatchers.argThat(values -> "PHYSICAL".equals(values.get("deleteType")))
        );
    }

    @Test
    void deleteSoftDeletesAScheduleWithAssignmentHistoryToPreservePastShifts() {
        Schedule schedule = schedule(SCHEDULE_ID);
        when(scheduleRepository.findByIdForUpdate(SCHEDULE_ID)).thenReturn(Optional.of(schedule));
        when(assignmentRepository.countActiveAssignments(SCHEDULE_ID, LocalDate.parse("2026-12-05")))
                .thenReturn(0L);
        when(assignmentRepository.existsBySchedule_Id(SCHEDULE_ID)).thenReturn(true);
        when(scheduleRepository.save(schedule)).thenReturn(schedule);

        service.delete(SCHEDULE_ID, ADMIN_ID);

        assertThat(schedule.isActive()).isFalse();
        verify(scheduleRepository, never()).delete(any(Schedule.class));
        verify(auditLogService).record(
                eq(ADMIN_ID), eq("SCHEDULE_DELETED"), eq("SCHEDULE"), eq(SCHEDULE_ID.toString()),
                any(),
                org.mockito.ArgumentMatchers.argThat(values -> "SOFT".equals(values.get("deleteType")))
        );
    }

    @Test
    void deleteRejectsActiveAssignmentsWithConflict() {
        when(scheduleRepository.findByIdForUpdate(SCHEDULE_ID)).thenReturn(Optional.of(schedule(SCHEDULE_ID)));
        when(assignmentRepository.countActiveAssignments(SCHEDULE_ID, LocalDate.parse("2026-12-05")))
                .thenReturn(2L);

        assertThatThrownBy(() -> service.delete(SCHEDULE_ID, ADMIN_ID))
                .isInstanceOf(ScheduleConflictException.class)
                .hasMessageContaining("active assignment");

        verify(scheduleRepository, never()).delete(any(Schedule.class));
        verify(scheduleRepository, never()).save(any(Schedule.class));
        verify(auditLogService, never()).record(any(), any(), any(), any(), any(), any());
    }

    @Test
    void listOnlyLoadsActiveSchedules() {
        when(scheduleRepository.searchSchedules(any())).thenReturn(new org.springframework.data.domain.PageImpl<>(List.of()));

        service.list(org.springframework.data.domain.PageRequest.of(0, 20));

        verify(scheduleRepository).searchSchedules(org.springframework.data.domain.PageRequest.of(0, 20));
    }

    @Test
    void refusesToEditAScheduleWithAssignmentHistory() {
        when(scheduleRepository.findByIdForUpdate(SCHEDULE_ID)).thenReturn(Optional.of(schedule(SCHEDULE_ID)));
        when(assignmentRepository.existsBySchedule_Id(SCHEDULE_ID)).thenReturn(true);

        assertThatThrownBy(() -> service.update(SCHEDULE_ID, fixedScheduleRequest(), ADMIN_ID))
                .isInstanceOf(ScheduleConflictException.class)
                .hasMessageContaining("assignment history");

        verify(scheduleRepository, never()).save(any(Schedule.class));
    }

    private ScheduleDefinitionRequest fixedScheduleRequest() {
        return new ScheduleDefinitionRequest(
                " Weekday shift ",
                ScheduleType.FIXED,
                LocalTime.of(9, 0),
                LocalTime.of(17, 0),
                null,
                null,
                null,
                null,
                null,
                Set.of(5, 1, 2, 3, 4)
        );
    }

    private Schedule schedule(Long id) {
        Schedule schedule = new Schedule();
        schedule.setId(id);
        schedule.setName("Weekday shift");
        schedule.setScheduleType(ScheduleType.FIXED);
        schedule.setFixedStartTime(LocalTime.of(9, 0));
        schedule.setFixedEndTime(LocalTime.of(17, 0));
        schedule.setWorkingDays(Set.of(1, 2, 3, 4, 5));
        schedule.setActive(true);
        return schedule;
    }

    private EmployeeAccount employee(Long id, EmployeeRole role) {
        EmployeeAccount account = new EmployeeAccount();
        account.setId(id);
        account.setRole(role);
        account.setActive(true);
        account.setEmployeeCode("EMP-1");
        account.setFirstName("Test");
        account.setLastName("Employee");
        return account;
    }
}
