package com.likers.ams.task;

import com.likers.ams.attendance.AttendanceBreak;
import com.likers.ams.attendance.AttendanceBreakRepository;
import com.likers.ams.attendance.AttendanceSession;
import com.likers.ams.attendance.AttendanceSessionRepository;
import com.likers.ams.audit.AuditLogService;
import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.task.api.TaskTimerResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TaskTimerServiceTest {
    private static final Long EMPLOYEE_ID = 42L;
    private static final Long SESSION_ID = 701L;
    private static final Long ASSIGNMENT_ID = 901L;
    private static final Instant NOW = Instant.parse("2026-12-04T20:00:00Z");
    private static final Clock CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    @Mock
    private TaskRepository taskRepository;
    @Mock
    private TaskAssignmentRepository taskAssignmentRepository;
    @Mock
    private TaskTimerRepository taskTimerRepository;
    @Mock
    private AttendanceSessionRepository attendanceSessionRepository;
    @Mock
    private AttendanceBreakRepository attendanceBreakRepository;
    @Mock
    private EmployeeAccountRepository employeeAccountRepository;
    @Mock
    private AuditLogService auditLogService;

    private EmployeeAccount employee;
    private AttendanceSession session;
    private TaskAssignment assignment;
    private TaskTimerService service;

    @BeforeEach
    void setUp() {
        employee = new EmployeeAccount();
        employee.setId(EMPLOYEE_ID);
        employee.setRole(EmployeeRole.EMPLOYEE);
        employee.setActive(true);
        session = new AttendanceSession();
        session.setId(SESSION_ID);
        session.setEmployee(employee);
        session.setWorkday(LocalDate.of(2026, 12, 5));
        session.setClockInAtUtc(LocalDateTime.of(2026, 12, 4, 19, 0));
        assignment = new TaskAssignment();
        assignment.setId(ASSIGNMENT_ID);
        assignment.setEmployee(employee);
        assignment.setTask(task(44L));
        assignment.setTaskTitleSnapshot("Prepare release notes");
        assignment.setScheduledFor(session.getWorkday());
        assignment.setStatus(TaskAssignmentStatus.TODO);
        service = new TaskTimerService(
                taskRepository,
                taskAssignmentRepository,
                taskTimerRepository,
                attendanceSessionRepository,
                attendanceBreakRepository,
                employeeAccountRepository,
                auditLogService,
                CLOCK
        );
    }

    @Test
    void startingTimerCreatesIntervalAndMovesTodoAssignmentToInProgress() {
        stubStartAccess();
        stubNoActiveBreak();
        stubNoActiveTimer();
        stubAssignment();
        when(taskTimerRepository.findByEmployee_IdAndAttendanceSession_IdOrderByStartedAtUtcAsc(
                EMPLOYEE_ID,
                SESSION_ID
        )).thenReturn(List.of());
        when(taskTimerRepository.saveAndFlush(any(TaskTimer.class))).thenAnswer(invocation -> {
            TaskTimer timer = invocation.<TaskTimer>getArgument(0);
            timer.setId(501L);
            return timer;
        });

        TaskTimerResponse response = service.start(EMPLOYEE_ID, ASSIGNMENT_ID);

        assertThat(response.id()).isEqualTo(501L);
        assertThat(response.startedAtUtc()).isEqualTo(LocalDateTime.of(2026, 12, 4, 20, 0));
        assertThat(response.endedAtUtc()).isNull();
        assertThat(response.endReason()).isNull();
        assertThat(assignment.getStatus()).isEqualTo(TaskAssignmentStatus.IN_PROGRESS);
        verify(taskTimerRepository).saveAndFlush(any(TaskTimer.class));
        verify(auditLogService).record(
                eq(EMPLOYEE_ID),
                eq("TASK_TIMER_STARTED"),
                eq("TASK_TIMER"),
                eq("501"),
                eq(null),
                anyMap()
        );
    }

    @Test
    void timerCannotStartWithoutActiveAttendance() {
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.start(EMPLOYEE_ID, ASSIGNMENT_ID))
                .isInstanceOf(TaskConflictException.class)
                .hasMessageContaining("active attendance");

        verify(taskTimerRepository, never()).saveAndFlush(any());
    }

    @Test
    void timerCannotStartDuringAnActiveBreak() {
        stubStartAccess();
        when(attendanceBreakRepository.findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(new AttendanceBreak()));

        assertThatThrownBy(() -> service.start(EMPLOYEE_ID, ASSIGNMENT_ID))
                .isInstanceOf(TaskConflictException.class)
                .hasMessageContaining("break");

        verify(taskTimerRepository, never()).saveAndFlush(any());
    }

    @Test
    void employeeCannotRunTwoTaskTimersAtOnce() {
        stubStartAccess();
        stubNoActiveBreak();
        when(taskTimerRepository.findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(activeTimer(501L)));

        assertThatThrownBy(() -> service.start(EMPLOYEE_ID, ASSIGNMENT_ID))
                .isInstanceOf(TaskConflictException.class)
                .hasMessageContaining("already running");

        verify(taskTimerRepository, never()).saveAndFlush(any());
    }

    @Test
    void timerCannotStartWhileWaitingForAdminCheck() {
        stubStartAccess();
        stubNoActiveBreak();
        stubNoActiveTimer();
        assignment.setStatus(TaskAssignmentStatus.DONE);
        when(taskAssignmentRepository.findByIdForUpdate(ASSIGNMENT_ID)).thenReturn(Optional.of(assignment));

        assertThatThrownBy(() -> service.start(EMPLOYEE_ID, ASSIGNMENT_ID))
                .isInstanceOf(TaskConflictException.class)
                .hasMessageContaining("waiting for the admin check");

        verify(taskTimerRepository, never()).saveAndFlush(any());
    }

    @Test
    void timerCannotStartWhenAssignmentIsCompleted() {
        stubStartAccess();
        stubNoActiveBreak();
        stubNoActiveTimer();
        assignment.setStatus(TaskAssignmentStatus.DONE);
        assignment.setCompletedAtUtc(LocalDateTime.of(2026, 12, 4, 19, 0));
        when(taskAssignmentRepository.findByIdForUpdate(ASSIGNMENT_ID)).thenReturn(Optional.of(assignment));

        assertThatThrownBy(() -> service.start(EMPLOYEE_ID, ASSIGNMENT_ID))
                .isInstanceOf(TaskConflictException.class)
                .hasMessageContaining("already completed");

        verify(taskTimerRepository, never()).saveAndFlush(any());
    }

    @Test
    void employeeCannotStartAnotherEmployeesAssignment() {
        stubStartAccess();
        stubNoActiveBreak();
        stubNoActiveTimer();
        TaskAssignment other = new TaskAssignment();
        other.setId(ASSIGNMENT_ID);
        EmployeeAccount otherEmployee = new EmployeeAccount();
        otherEmployee.setId(99L);
        other.setEmployee(otherEmployee);
        when(taskAssignmentRepository.findByIdForUpdate(ASSIGNMENT_ID)).thenReturn(Optional.of(other));

        assertThatThrownBy(() -> service.start(EMPLOYEE_ID, ASSIGNMENT_ID))
                .isInstanceOf(TaskNotFoundException.class);

        verify(taskTimerRepository, never()).saveAndFlush(any());
    }

    @Test
    void stopIsRejectedWhenAssignmentIsCompleted() {
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(session));
        assignment.setStatus(TaskAssignmentStatus.DONE);
        assignment.setCompletedAtUtc(LocalDateTime.of(2026, 12, 4, 19, 0));
        TaskTimer timer = activeTimer(501L);
        when(taskTimerRepository.findByIdAndEmployee_Id(501L, EMPLOYEE_ID)).thenReturn(Optional.of(timer));
        when(taskTimerRepository.findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(timer));

        assertThatThrownBy(() -> service.stop(EMPLOYEE_ID, 501L))
                .isInstanceOf(TaskConflictException.class)
                .hasMessageContaining("already completed");

        verify(taskTimerRepository, never()).saveAndFlush(any());
    }

    @Test
    void employeeCannotStopAnotherEmployeesTimer() {
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(session));
        TaskTimer ownTimer = activeTimer(501L);
        when(taskTimerRepository.findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(ownTimer));

        assertThatThrownBy(() -> service.stop(EMPLOYEE_ID, 502L))
                .isInstanceOf(TaskConflictException.class)
                .hasMessageContaining("not active");

        verify(taskTimerRepository, never()).saveAndFlush(any());
    }

    @Test
    void manualStopEndsTheActiveIntervalWithManualReason() {
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(session));
        TaskTimer timer = activeTimer(501L);
        when(taskTimerRepository.findByIdAndEmployee_Id(501L, EMPLOYEE_ID)).thenReturn(Optional.of(timer));
        when(taskTimerRepository.findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(timer));
        when(taskTimerRepository.saveAndFlush(timer)).thenReturn(timer);

        TaskTimerResponse response = service.stop(EMPLOYEE_ID, 501L);

        assertThat(response.endedAtUtc()).isEqualTo(LocalDateTime.of(2026, 12, 4, 20, 0));
        assertThat(response.endReason()).isEqualTo(TaskTimerEndReason.MANUAL);
        assertThat(response.durationSeconds()).isEqualTo(1800);
    }

    @Test
    void breakLifecyclePausesTheMatchingTimerAtTheBreakTimestamp() {
        TaskTimer timer = activeTimer(501L);
        when(taskTimerRepository.findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(timer));
        when(taskTimerRepository.saveAndFlush(timer)).thenReturn(timer);

        service.pauseForBreak(EMPLOYEE_ID, SESSION_ID, LocalDateTime.of(2026, 12, 4, 20, 0));

        assertThat(timer.getEndedAtUtc()).isEqualTo(LocalDateTime.of(2026, 12, 4, 20, 0));
        assertThat(timer.getEndReason()).isEqualTo(TaskTimerEndReason.BREAK);
    }

    @Test
    void clockOutLifecycleStopsTheMatchingTimerAtTheClockOutTimestamp() {
        TaskTimer timer = activeTimer(501L);
        when(taskTimerRepository.findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(timer));
        when(taskTimerRepository.saveAndFlush(timer)).thenReturn(timer);

        service.stopForClockOut(EMPLOYEE_ID, SESSION_ID, LocalDateTime.of(2026, 12, 4, 20, 0));

        assertThat(timer.getEndedAtUtc()).isEqualTo(LocalDateTime.of(2026, 12, 4, 20, 0));
        assertThat(timer.getEndReason()).isEqualTo(TaskTimerEndReason.CLOCK_OUT);
    }

    private Task task(Long id) {
        Task task = new Task();
        task.setId(id);
        task.setTitle("Prepare release notes");
        task.setPriority(TaskPriority.MEDIUM);
        task.setRecurrence(TaskRecurrence.NONE);
        task.setArchived(false);
        return task;
    }

    private void stubStartAccess() {
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(session));
    }

    private void stubNoActiveBreak() {
        when(attendanceBreakRepository.findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(EMPLOYEE_ID))
                .thenReturn(Optional.empty());
    }

    private void stubNoActiveTimer() {
        when(taskTimerRepository.findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(EMPLOYEE_ID))
                .thenReturn(Optional.empty());
    }

    private void stubAssignment() {
        when(taskAssignmentRepository.findByIdForUpdate(ASSIGNMENT_ID)).thenReturn(Optional.of(assignment));
        when(taskRepository.findByIdForUpdate(44L)).thenReturn(Optional.of(assignment.getTask()));
    }

    private TaskTimer activeTimer(Long id) {
        TaskTimer timer = new TaskTimer();
        timer.setId(id);
        timer.setTaskAssignment(assignment);
        timer.setEmployee(employee);
        timer.setAttendanceSession(session);
        timer.setStartedAtUtc(LocalDateTime.of(2026, 12, 4, 19, 30));
        timer.setCreatedAtUtc(LocalDateTime.of(2026, 12, 4, 19, 30));
        return timer;
    }
}
