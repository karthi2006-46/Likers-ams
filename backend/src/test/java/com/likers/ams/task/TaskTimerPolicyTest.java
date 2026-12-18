package com.likers.ams.task;

import com.likers.ams.attendance.AttendanceBreakRepository;
import com.likers.ams.attendance.AttendanceSession;
import com.likers.ams.attendance.AttendanceSessionRepository;
import com.likers.ams.audit.AuditLogService;
import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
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
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TaskTimerPolicyTest {
    private static final Instant NOW = Instant.parse("2026-12-05T15:00:00Z");
    private static final Long EMPLOYEE_ID = 42L;
    private static final Long ASSIGNMENT_ID = 901L;

    @Mock private TaskRepository taskRepository;
    @Mock private TaskAssignmentRepository taskAssignmentRepository;
    @Mock private TaskTimerRepository taskTimerRepository;
    @Mock private AttendanceSessionRepository attendanceSessionRepository;
    @Mock private AttendanceBreakRepository attendanceBreakRepository;
    @Mock private EmployeeAccountRepository employeeAccountRepository;
    @Mock private AuditLogService auditLogService;

    private TaskTimerService service;
    private Task task;
    private TaskAssignment assignment;
    private AttendanceSession session;

    @BeforeEach
    void setUp() {
        service = new TaskTimerService(
                taskRepository,
                taskAssignmentRepository,
                taskTimerRepository,
                attendanceSessionRepository,
                attendanceBreakRepository,
                employeeAccountRepository,
                auditLogService,
                Clock.fixed(NOW, ZoneOffset.UTC)
        );
        EmployeeAccount employee = new EmployeeAccount();
        employee.setId(EMPLOYEE_ID);
        employee.setRole(EmployeeRole.EMPLOYEE);
        employee.setActive(true);

        session = new AttendanceSession();
        session.setId(701L);
        session.setEmployee(employee);
        session.setWorkday(LocalDate.of(2026, 12, 5));
        session.setClockInAtUtc(LocalDateTime.of(2026, 12, 5, 3, 30));

        task = new Task();
        task.setId(12L);
        task.setTitle("Prepare release notes");
        task.setStartsOn(LocalDate.of(2026, 12, 1));
        task.setDueOn(LocalDate.of(2026, 12, 10));

        assignment = new TaskAssignment();
        assignment.setId(ASSIGNMENT_ID);
        assignment.setEmployee(employee);
        assignment.setTask(task);
        assignment.setStatus(TaskAssignmentStatus.IN_PROGRESS);
        assignment.setScheduledFor(LocalDate.of(2026, 12, 1));

        lenient().when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        lenient().when(attendanceSessionRepository
                        .findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(session));
        lenient().when(attendanceBreakRepository
                        .findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(EMPLOYEE_ID))
                .thenReturn(Optional.empty());
        lenient().when(taskTimerRepository
                        .findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(EMPLOYEE_ID))
                .thenReturn(Optional.empty());
        lenient().when(taskAssignmentRepository.findByIdForUpdate(ASSIGNMENT_ID)).thenReturn(Optional.of(assignment));
        lenient().when(taskRepository.findByIdForUpdate(12L)).thenReturn(Optional.of(task));
    }

    @Test
    void startBeforeTheTaskStartDateIsRejected() {
        task.setStartsOn(LocalDate.of(2026, 12, 6));

        assertThatThrownBy(() -> service.start(EMPLOYEE_ID, ASSIGNMENT_ID))
                .isInstanceOf(TaskConflictException.class)
                .hasMessageContaining("not started");
    }

    @Test
    void startAfterTheDueDateIsRejectedAsOverdue() {
        task.setDueOn(LocalDate.of(2026, 12, 4));

        assertThatThrownBy(() -> service.start(EMPLOYEE_ID, ASSIGNMENT_ID))
                .isInstanceOf(TaskConflictException.class)
                .hasMessageContaining("overdue");
    }

    @Test
    void aTimerCanResumeOnALaterDayThanTheAssignmentDate() {
        when(taskTimerRepository.saveAndFlush(any(TaskTimer.class))).thenAnswer(invocation -> {
            TaskTimer timer = invocation.getArgument(0);
            timer.setId(501L);
            return timer;
        });

        service.start(EMPLOYEE_ID, ASSIGNMENT_ID);

        verify(taskTimerRepository).saveAndFlush(any(TaskTimer.class));
    }

    @Test
    void totalWorkedSecondsSumsAllSegments() {
        TaskTimer ended = new TaskTimer();
        ended.setStartedAtUtc(LocalDateTime.of(2026, 12, 5, 12, 0));
        ended.setEndedAtUtc(LocalDateTime.of(2026, 12, 5, 12, 30));
        TaskTimer running = new TaskTimer();
        running.setStartedAtUtc(LocalDateTime.of(2026, 12, 5, 13, 0));
        when(taskTimerRepository.findByTaskAssignment_IdOrderByStartedAtUtcAsc(ASSIGNMENT_ID))
                .thenReturn(List.of(ended, running));

        assertThat(service.totalWorkedSeconds(ASSIGNMENT_ID)).isEqualTo(9000);
    }
}
