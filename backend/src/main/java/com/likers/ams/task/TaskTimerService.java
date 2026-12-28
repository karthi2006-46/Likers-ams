package com.likers.ams.task;

import com.likers.ams.attendance.AttendanceBreak;
import com.likers.ams.attendance.AttendanceBreakRepository;
import com.likers.ams.attendance.AttendanceSession;
import com.likers.ams.attendance.AttendanceSessionRepository;
import com.likers.ams.audit.AuditLogService;
import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.employee.EmployeeNotFoundException;
import com.likers.ams.task.api.TaskTimerResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class TaskTimerService {
    private final TaskRepository taskRepository;
    private final TaskAssignmentRepository taskAssignmentRepository;
    private final TaskTimerRepository taskTimerRepository;
    private final AttendanceSessionRepository attendanceSessionRepository;
    private final AttendanceBreakRepository attendanceBreakRepository;
    private final EmployeeAccountRepository employeeAccountRepository;
    private final AuditLogService auditLogService;
    private final Clock clock;

    public TaskTimerService(
            TaskRepository taskRepository,
            TaskAssignmentRepository taskAssignmentRepository,
            TaskTimerRepository taskTimerRepository,
            AttendanceSessionRepository attendanceSessionRepository,
            AttendanceBreakRepository attendanceBreakRepository,
            EmployeeAccountRepository employeeAccountRepository,
            AuditLogService auditLogService,
            Clock clock
    ) {
        this.taskRepository = taskRepository;
        this.taskAssignmentRepository = taskAssignmentRepository;
        this.taskTimerRepository = taskTimerRepository;
        this.attendanceSessionRepository = attendanceSessionRepository;
        this.attendanceBreakRepository = attendanceBreakRepository;
        this.employeeAccountRepository = employeeAccountRepository;
        this.auditLogService = auditLogService;
        this.clock = clock;
    }

    @Transactional
    public TaskTimerResponse start(Long employeeId, Long taskAssignmentId) {
        EmployeeAccount employee = lockActiveEmployee(employeeId);
        AttendanceSession session = activeAttendance(employeeId);
        if (attendanceBreakRepository
                .findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(employeeId)
                .isPresent()) {
            throw new TaskConflictException("A task timer cannot start during an active break.");
        }
        if (taskTimerRepository
                .findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(employeeId)
                .isPresent()) {
            throw new TaskConflictException("A task timer is already running.");
        }

        TaskAssignment assignment = taskAssignmentRepository.findByIdForUpdate(taskAssignmentId)
                .orElseThrow(() -> new TaskNotFoundException(taskAssignmentId));
        if (!assignment.getEmployee().getId().equals(employeeId)) {
            throw new TaskNotFoundException(taskAssignmentId);
        }
        if (assignment.isCompleted()) {
            throw new TaskConflictException("This task assignment is already completed.");
        }
        if (assignment.isAwaitingAdminCheck()) {
            throw new TaskConflictException("This task is waiting for the admin check.");
        }
        Task task = taskRepository.findByIdForUpdate(assignment.getTask().getId())
                .orElseThrow(() -> new TaskNotFoundException(assignment.getTask().getId()));
        if (task.isArchived()) {
            throw new TaskConflictException("An archived task cannot be timed.");
        }
        if (assignment.getStatus() == TaskAssignmentStatus.CANCELLED
                || assignment.getStatus() == TaskAssignmentStatus.BLOCKED
                || assignment.getStatus() == TaskAssignmentStatus.ON_HOLD) {
            throw new TaskConflictException("This task assignment is not available for timing.");
        }
        // Policy 5.1: start only on/after the task start date and before the (possibly
        // extended) due date has passed; resume on later days is allowed.
        LocalDate workday = session.getWorkday();
        if (task.getStartsOn() != null && workday.isBefore(task.getStartsOn())) {
            throw new TaskConflictException("This task has not started yet.");
        }
        LocalDate due = assignment.getEffectiveDueOn() != null
                ? assignment.getEffectiveDueOn()
                : task.getDueOn();
        if (due != null && workday.isAfter(due)) {
            throw new TaskConflictException("This task is overdue. Request an extension first.");
        }

        LocalDateTime nowUtc = utcNow();
        if (!nowUtc.isAfter(session.getClockInAtUtc())) {
            throw new TaskConflictException("A task timer must start after Clock In.");
        }
        assertAfterLatestBreak(session, nowUtc);
        assertAfterLatestTimer(employeeId, session.getId(), nowUtc);

        if (assignment.getStatus() == TaskAssignmentStatus.TODO) {
            Map<String, Object> statusBefore = assignmentSnapshot(assignment);
            assignment.setStatus(TaskAssignmentStatus.IN_PROGRESS);
            assignment.setUpdatedAtUtc(nowUtc);
            taskAssignmentRepository.save(assignment);
            auditLogService.record(
                    employeeId,
                    "TASK_ASSIGNMENT_STATUS_CHANGED",
                    "TASK_ASSIGNMENT",
                    assignment.getId().toString(),
                    statusBefore,
                    assignmentSnapshot(assignment)
            );
        }

        TaskTimer timer = new TaskTimer();
        timer.setTaskAssignment(assignment);
        timer.setEmployee(employee);
        timer.setAttendanceSession(session);
        timer.setStartedAtUtc(nowUtc);
        timer.setCreatedAtUtc(nowUtc);
        TaskTimer saved = taskTimerRepository.saveAndFlush(timer);
        auditLogService.record(
                employeeId,
                "TASK_TIMER_STARTED",
                "TASK_TIMER",
                saved.getId().toString(),
                null,
                timerSnapshot(saved)
        );
        return toResponse(saved, clock.instant());
    }

    @Transactional
    public TaskTimerResponse stop(Long employeeId, Long timerId) {
        lockActiveEmployee(employeeId);
        AttendanceSession session = activeAttendance(employeeId);
        TaskTimer activeTimer = taskTimerRepository
                .findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(employeeId)
                .filter(timer -> timer.getId().equals(timerId))
                .orElseThrow(() -> new TaskConflictException("The requested task timer is not active."));
        TaskTimer timer = taskTimerRepository.findByIdAndEmployee_Id(timerId, employeeId)
                .filter(value -> value.getEndedAtUtc() == null)
                .orElseThrow(() -> new TaskNotFoundException(timerId));
        if (timer.getTaskAssignment().isCompleted()) {
            throw new TaskConflictException("This task assignment is already completed.");
        }
        if (!timer.getAttendanceSession().getId().equals(session.getId())
                || !activeTimer.getAttendanceSession().getId().equals(session.getId())) {
            throw new TaskConflictException("The active task timer belongs to another attendance session.");
        }

        LocalDateTime endedAtUtc = utcNow();
        if (!endedAtUtc.isAfter(timer.getStartedAtUtc())) {
            throw new TaskConflictException("Timer stop must occur after timer start.");
        }
        endTimer(timer, endedAtUtc, TaskTimerEndReason.MANUAL, "TASK_TIMER_STOPPED");
        return toResponse(timer, clock.instant());
    }

    @Transactional(readOnly = true)
    public Optional<TaskTimerResponse> active(Long employeeId) {
        Instant now = clock.instant();
        return taskTimerRepository.findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(employeeId)
                .map(timer -> toResponse(timer, now));
    }

    @Transactional
    public void pauseForBreak(Long employeeId, Long attendanceSessionId, LocalDateTime endedAtUtc) {
        taskTimerRepository.findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(employeeId)
                .ifPresent(timer -> {
                    if (!timer.getAttendanceSession().getId().equals(attendanceSessionId)) {
                        throw new TaskConflictException("The active task timer belongs to another attendance session.");
                    }
                    endTimer(timer, endedAtUtc, TaskTimerEndReason.BREAK, "TASK_TIMER_PAUSED_FOR_BREAK");
                });
    }

    @Transactional
    public void stopForClockOut(Long employeeId, Long attendanceSessionId, LocalDateTime endedAtUtc) {
        taskTimerRepository.findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(employeeId)
                .ifPresent(timer -> {
                    if (!timer.getAttendanceSession().getId().equals(attendanceSessionId)) {
                        throw new TaskConflictException("The active task timer belongs to another attendance session.");
                    }
                    endTimer(timer, endedAtUtc, TaskTimerEndReason.CLOCK_OUT, "TASK_TIMER_STOPPED_AT_CLOCK_OUT");
                });
    }

    /** End-of-day auto close (Policy 4.1/4.8): stop a running timer at the auto-close moment. */
    @Transactional
    public void stopForAutoClose(Long employeeId, Long attendanceSessionId, LocalDateTime endedAtUtc) {
        taskTimerRepository.findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(employeeId)
                .ifPresent(timer -> {
                    if (!timer.getAttendanceSession().getId().equals(attendanceSessionId)) {
                        throw new TaskConflictException("The active task timer belongs to another attendance session.");
                    }
                    endTimer(timer, endedAtUtc, TaskTimerEndReason.AUTO_CLOSE, "TASK_TIMER_STOPPED_AT_AUTO_CLOSE");
                });
    }

    private void endTimer(
            TaskTimer timer,
            LocalDateTime endedAtUtc,
            TaskTimerEndReason reason,
            String auditAction
    ) {
        if (!endedAtUtc.isAfter(timer.getStartedAtUtc())) {
            throw new TaskConflictException("Timer stop must occur after timer start.");
        }
        Map<String, Object> before = timerSnapshot(timer);
        timer.setEndedAtUtc(endedAtUtc);
        timer.setEndReason(reason);
        TaskTimer saved = taskTimerRepository.saveAndFlush(timer);
        auditLogService.record(
                timer.getEmployee().getId(),
                auditAction,
                "TASK_TIMER",
                saved.getId().toString(),
                before,
                timerSnapshot(saved)
        );
    }

    private EmployeeAccount lockActiveEmployee(Long employeeId) {
        EmployeeAccount employee = employeeAccountRepository.findByIdForUpdate(employeeId)
                .orElseThrow(() -> new EmployeeNotFoundException(employeeId));
        if (employee.getRole() != EmployeeRole.EMPLOYEE || !employee.isActive()) {
            throw new EmployeeNotFoundException(employeeId);
        }
        return employee;
    }

    private AttendanceSession activeAttendance(Long employeeId) {
        return attendanceSessionRepository
                .findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(employeeId)
                .orElseThrow(() -> new TaskConflictException("An active attendance session is required."));
    }

    private void assertAfterLatestBreak(AttendanceSession session, LocalDateTime nowUtc) {
        List<AttendanceBreak> breaks = attendanceBreakRepository
                .findByAttendanceSession_IdOrderByStartedAtUtcAsc(session.getId());
        if (!breaks.isEmpty()) {
            LocalDateTime latestBreakEnd = breaks.getLast().getEndedAtUtc();
            if (latestBreakEnd == null || nowUtc.isBefore(latestBreakEnd)) {
                throw new TaskConflictException("A timer cannot start before the latest break has ended.");
            }
        }
    }

    private void assertAfterLatestTimer(Long employeeId, Long sessionId, LocalDateTime nowUtc) {
        List<TaskTimer> timers = taskTimerRepository
                .findByEmployee_IdAndAttendanceSession_IdOrderByStartedAtUtcAsc(employeeId, sessionId);
        if (!timers.isEmpty()) {
            LocalDateTime latestTimerEnd = timers.getLast().getEndedAtUtc();
            if (latestTimerEnd == null || nowUtc.isBefore(latestTimerEnd)) {
                throw new TaskConflictException("A new timer cannot overlap the previous timer interval.");
            }
        }
    }

    private TaskTimerResponse toResponse(TaskTimer timer, Instant now) {
        return new TaskTimerResponse(
                timer.getId(),
                timer.getTaskAssignment().getId(),
                timer.getAttendanceSession().getId(),
                timer.getStartedAtUtc(),
                timer.getEndedAtUtc(),
                timer.getEndReason(),
                timer.getEndReason() == null ? null : timer.getEndReason().label(),
                timerDuration(timer, now)
        );
    }

    /** Total time across all segments of one assignment (running segment included). */
    @Transactional(readOnly = true)
    public long totalWorkedSeconds(Long assignmentId) {
        Instant now = clock.instant();
        return taskTimerRepository.findByTaskAssignment_IdOrderByStartedAtUtcAsc(assignmentId).stream()
                .mapToLong(timer -> timerDuration(timer, now))
                .sum();
    }

    public long timerDuration(TaskTimer timer, Instant now) {
        LocalDateTime throughUtc = timer.getEndedAtUtc() == null
                ? LocalDateTime.ofInstant(now, ZoneOffset.UTC)
                : timer.getEndedAtUtc();
        return Math.max(0, Duration.between(timer.getStartedAtUtc(), throughUtc).toSeconds());
    }

    private Map<String, Object> assignmentSnapshot(TaskAssignment assignment) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("taskId", assignment.getTask().getId());
        values.put("employeeId", assignment.getEmployee().getId());
        values.put("scheduledFor", assignment.getScheduledFor());
        values.put("status", assignment.getStatus().name());
        return values;
    }

    private Map<String, Object> timerSnapshot(TaskTimer timer) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("taskAssignmentId", timer.getTaskAssignment().getId());
        values.put("employeeId", timer.getEmployee().getId());
        values.put("attendanceSessionId", timer.getAttendanceSession().getId());
        values.put("startedAtUtc", timer.getStartedAtUtc());
        values.put("endedAtUtc", timer.getEndedAtUtc());
        values.put("endReason", timer.getEndReason() == null ? null : timer.getEndReason().name());
        return values;
    }

    private LocalDateTime utcNow() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }
}
