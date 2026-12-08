package com.likers.ams.attendance;

import com.likers.ams.audit.AuditLogService;
import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.employee.EmployeeNotFoundException;
import com.likers.ams.attendance.api.AttendanceReviewSummaryResponse;
import com.likers.ams.attendance.api.TeamAttendanceItem;
import com.likers.ams.attendance.api.TeamAttendancePageResponse;
import com.likers.ams.schedule.ScheduleManagementService;
import com.likers.ams.schedule.api.ScheduleResponse;
import com.likers.ams.task.TaskTimerService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@Service
public class AttendanceManagementService {
    private static final String EMPLOYEE_WEB_SOURCE = "EMPLOYEE_WEB";

    private final AttendanceSessionRepository attendanceSessionRepository;
    private final AttendanceBreakRepository attendanceBreakRepository;
    private final EmployeeAccountRepository employeeAccountRepository;
    private final ScheduleManagementService scheduleManagementService;
    private final TaskTimerService taskTimerService;
    private final AuditLogService auditLogService;
    private final Clock clock;
    private final String companyTimeZone;

    public AttendanceManagementService(
            AttendanceSessionRepository attendanceSessionRepository,
            AttendanceBreakRepository attendanceBreakRepository,
            EmployeeAccountRepository employeeAccountRepository,
            ScheduleManagementService scheduleManagementService,
            TaskTimerService taskTimerService,
            AuditLogService auditLogService,
            Clock clock,
            @Value("${ams.company-time-zone:}") String companyTimeZone
    ) {
        this.attendanceSessionRepository = attendanceSessionRepository;
        this.attendanceBreakRepository = attendanceBreakRepository;
        this.employeeAccountRepository = employeeAccountRepository;
        this.scheduleManagementService = scheduleManagementService;
        this.taskTimerService = taskTimerService;
        this.auditLogService = auditLogService;
        this.clock = clock;
        this.companyTimeZone = companyTimeZone;
    }

    @Transactional(readOnly = true)
    public AttendanceResponse today(Long employeeId) {
        EmployeeAccount employee = findActiveEmployee(employeeId);
        Instant now = clock.instant();
        Optional<AttendanceSession> activeSession =
                attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(employeeId);
        if (activeSession.isPresent()) {
            return toResponse(activeSession.get(), now);
        }

        ZoneId zone = companyZone();
        LocalDate workday = LocalDate.ofInstant(now, zone);
        return attendanceSessionRepository.findByEmployee_IdAndWorkday(employeeId, workday)
                .map(session -> toResponse(session, now))
                .orElseGet(() -> notStarted(employee, workday, zone));
    }

    @Transactional(readOnly = true)
    public Page<AttendanceResponse> history(Long employeeId, LocalDate from, LocalDate to, Pageable pageable) {
        findActiveEmployee(employeeId);
        LocalDate end = to == null ? LocalDate.ofInstant(clock.instant(), companyZone()) : to;
        LocalDate start = from == null ? end.minusDays(29) : from;
        if (start.isAfter(end) || ChronoUnit.DAYS.between(start, end) > 365) {
            throw new AttendanceHistoryValidationException(
                    "Attendance history must be a valid date range of at most 366 days."
            );
        }

        Instant now = clock.instant();
        return attendanceSessionRepository
                .findByEmployee_IdAndWorkdayBetweenOrderByWorkdayDesc(employeeId, start, end, pageable)
                .map(session -> toResponse(session, now));
    }

    @Transactional(readOnly = true)
    public TeamAttendancePageResponse teamState(Pageable pageable) {
        ZoneId zone = companyZone();
        Instant now = clock.instant();
        LocalDate workday = LocalDate.ofInstant(now, zone);
        Page<EmployeeAccount> employees =
                employeeAccountRepository.findByRoleAndActiveTrue(EmployeeRole.EMPLOYEE, pageable);
        List<Long> employeeIds = employees.getContent().stream().map(EmployeeAccount::getId).toList();
        Map<Long, AttendanceSession> sessionsByEmployee = new LinkedHashMap<>();
        if (!employeeIds.isEmpty()) {
            attendanceSessionRepository.findByWorkdayAndEmployee_IdIn(workday, employeeIds)
                    .forEach(session -> sessionsByEmployee.put(session.getEmployee().getId(), session));
            attendanceSessionRepository.findByEmployee_IdInAndClockOutAtUtcIsNull(employeeIds)
                    .forEach(session -> sessionsByEmployee.put(session.getEmployee().getId(), session));
        }

        Page<TeamAttendanceItem> teamPage = employees.map(employee -> {
            AttendanceSession session = sessionsByEmployee.get(employee.getId());
            AttendanceResponse attendance = session == null
                    ? notStarted(employee, workday, zone)
                    : toResponse(session, now);
            return new TeamAttendanceItem(
                    employee.getId(),
                    employee.getEmployeeCode(),
                    employee.getFirstName() + " " + employee.getLastName(),
                    employee.getDepartment(),
                    employee.getDesignation(),
                    attendance
            );
        });
        return TeamAttendancePageResponse.from(teamPage);
    }

    @Transactional(readOnly = true)
    public AttendanceReviewSummaryResponse reviewSummary() {
        return new AttendanceReviewSummaryResponse(attendanceSessionRepository.countByNeedsReviewTrue());
    }

    @Transactional(readOnly = true)
    public AttendanceResponse adminResponse(Long sessionId) {
        AttendanceSession session = attendanceSessionRepository.findById(sessionId)
                .orElseThrow(() -> new AttendanceReviewNotFoundException(sessionId));
        return toResponse(session, clock.instant());
    }

    @Transactional(readOnly = true)
    public List<AttendanceResponse> attendanceResponses(Collection<AttendanceSession> sessions) {
        if (sessions.isEmpty()) {
            return List.of();
        }
        Map<Long, List<AttendanceBreak>> breaksBySession = new HashMap<>();
        List<Long> sessionIds = sessions.stream().map(AttendanceSession::getId).toList();
        attendanceBreakRepository.findByAttendanceSession_IdInOrderByStartedAtUtcAsc(sessionIds).forEach(attendanceBreak ->
                breaksBySession.computeIfAbsent(
                        attendanceBreak.getAttendanceSession().getId(), ignored -> new ArrayList<>()
                ).add(attendanceBreak)
        );
        Instant now = clock.instant();
        return sessions.stream()
                .map(session -> toResponse(
                        session,
                        now,
                        breaksBySession.getOrDefault(session.getId(), List.of())
                ))
                .toList();
    }

    @Transactional
    public AttendanceResponse clockIn(Long employeeId) {
        EmployeeAccount employee = lockActiveEmployee(employeeId);
        ZoneId zone = companyZone();
        Instant now = clock.instant();
        LocalDate workday = LocalDate.ofInstant(now, zone);

        if (attendanceSessionRepository
                .findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(employeeId)
                .isPresent()) {
            throw new AttendanceConflictException("An attendance session is already active.");
        }
        if (attendanceSessionRepository.findByEmployee_IdAndWorkday(employeeId, workday).isPresent()) {
            throw new AttendanceConflictException("Attendance has already been completed for this workday.");
        }

        ScheduleResponse schedule = scheduleManagementService.resolveForEmployeeWorkday(employeeId, workday)
                .filter(ScheduleResponse::active)
                .orElseThrow(() -> new AttendanceConflictException(
                        "No active schedule is assigned for this workday."
                ));
        if (!schedule.workingDays().contains(workday.getDayOfWeek().getValue())) {
            throw new AttendanceConflictException("This date is not a scheduled working day.");
        }

        LocalDateTime nowUtc = LocalDateTime.ofInstant(now, ZoneOffset.UTC);
        AttendanceSession session = new AttendanceSession();
        session.setEmployee(employee);
        session.setWorkday(workday);
        session.setClockInAtUtc(nowUtc);
        session.setTimezoneId(zone.getId());
        session.setClockInSource(EMPLOYEE_WEB_SOURCE);
        session.setNeedsReview(false);
        session.setCreatedAtUtc(nowUtc);
        session.setUpdatedAtUtc(nowUtc);

        AttendanceSession saved = attendanceSessionRepository.saveAndFlush(session);
        auditLogService.record(
                employeeId,
                "ATTENDANCE_CLOCKED_IN",
                "ATTENDANCE_SESSION",
                saved.getId().toString(),
                null,
                snapshot(saved)
        );
        return toResponse(saved, now);
    }

    @Transactional
    public AttendanceResponse clockOut(Long employeeId) {
        lockActiveEmployee(employeeId);
        Instant now = clock.instant();
        Optional<AttendanceSession> activeSession =
                attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(employeeId);

        if (activeSession.isEmpty()) {
            LocalDate workday = LocalDate.ofInstant(now, companyZone());
            return attendanceSessionRepository.findByEmployee_IdAndWorkday(employeeId, workday)
                    .filter(session -> session.getClockOutAtUtc() != null)
                    .map(session -> toResponse(session, now))
                    .orElseThrow(() -> new AttendanceConflictException(
                            "There is no active attendance session to clock out."
                    ));
        }

        AttendanceSession session = activeSession.get();
        if (attendanceBreakRepository
                .findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(employeeId)
                .isPresent()) {
            throw new AttendanceConflictException("End the active break before Clock Out.");
        }
        LocalDateTime nowUtc = LocalDateTime.ofInstant(now, ZoneOffset.UTC);
        if (!nowUtc.isAfter(session.getClockInAtUtc())) {
            throw new AttendanceConflictException("Clock Out must occur after Clock In.");
        }
        List<AttendanceBreak> breaks =
                attendanceBreakRepository.findByAttendanceSession_IdOrderByStartedAtUtcAsc(session.getId());
        if (!breaks.isEmpty()) {
            LocalDateTime lastBreakEnd = breaks.getLast().getEndedAtUtc();
            if (lastBreakEnd == null || nowUtc.isBefore(lastBreakEnd)) {
                throw new AttendanceConflictException("Clock Out must occur after the last break.");
            }
        }

        taskTimerService.stopForClockOut(employeeId, session.getId(), nowUtc);
        Map<String, Object> before = snapshot(session);
        session.setClockOutAtUtc(nowUtc);
        session.setClockOutSource(EMPLOYEE_WEB_SOURCE);
        session.setUpdatedAtUtc(nowUtc);
        AttendanceSession saved = attendanceSessionRepository.saveAndFlush(session);
        auditLogService.record(
                employeeId,
                "ATTENDANCE_CLOCKED_OUT",
                "ATTENDANCE_SESSION",
                saved.getId().toString(),
                before,
                snapshot(saved)
        );
        return toResponse(saved, now);
    }

    @Transactional
    public AttendanceResponse startBreak(Long employeeId) {
        EmployeeAccount employee = lockActiveEmployee(employeeId);
        AttendanceSession session = attendanceSessionRepository
                .findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(employeeId)
                .orElseThrow(() -> new AttendanceConflictException(
                        "A break requires an active attendance session."
                ));
        if (attendanceBreakRepository
                .findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(employeeId)
                .isPresent()) {
            throw new AttendanceConflictException("A break is already active.");
        }

        Instant now = clock.instant();
        LocalDateTime nowUtc = LocalDateTime.ofInstant(now, ZoneOffset.UTC);
        if (!nowUtc.isAfter(session.getClockInAtUtc())) {
            throw new AttendanceConflictException("A break must start after Clock In.");
        }
        List<AttendanceBreak> previousBreaks =
                attendanceBreakRepository.findByAttendanceSession_IdOrderByStartedAtUtcAsc(session.getId());
        if (!previousBreaks.isEmpty()) {
            LocalDateTime previousBreakEnd = previousBreaks.getLast().getEndedAtUtc();
            if (previousBreakEnd == null || nowUtc.isBefore(previousBreakEnd)) {
                throw new AttendanceConflictException("A new break must start after the previous break.");
            }
        }

        taskTimerService.pauseForBreak(employeeId, session.getId(), nowUtc);
        AttendanceBreak attendanceBreak = new AttendanceBreak();
        attendanceBreak.setAttendanceSession(session);
        attendanceBreak.setEmployee(employee);
        attendanceBreak.setStartedAtUtc(nowUtc);
        attendanceBreak.setStartSource(EMPLOYEE_WEB_SOURCE);
        attendanceBreak.setCreatedAtUtc(nowUtc);
        AttendanceBreak saved = attendanceBreakRepository.saveAndFlush(attendanceBreak);
        session.setUpdatedAtUtc(nowUtc);
        auditLogService.record(
                employeeId,
                "ATTENDANCE_BREAK_STARTED",
                "ATTENDANCE_BREAK",
                saved.getId().toString(),
                null,
                snapshot(saved)
        );
        return toResponse(session, now);
    }

    @Transactional
    public AttendanceResponse endBreak(Long employeeId, Long breakId) {
        lockActiveEmployee(employeeId);
        AttendanceSession session = attendanceSessionRepository
                .findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(employeeId)
                .orElseThrow(() -> new AttendanceConflictException(
                        "An active attendance session is required to end a break."
                ));
        AttendanceBreak attendanceBreak = attendanceBreakRepository
                .findByIdAndAttendanceSession_IdAndEmployee_Id(breakId, session.getId(), employeeId)
                .filter(value -> value.getEndedAtUtc() == null)
                .orElseThrow(() -> new AttendanceConflictException(
                        "The requested active break was not found in the current attendance session."
                ));

        Instant now = clock.instant();
        LocalDateTime nowUtc = LocalDateTime.ofInstant(now, ZoneOffset.UTC);
        if (!nowUtc.isAfter(attendanceBreak.getStartedAtUtc())) {
            throw new AttendanceConflictException("Break end must occur after break start.");
        }

        Map<String, Object> before = snapshot(attendanceBreak);
        attendanceBreak.setEndedAtUtc(nowUtc);
        attendanceBreak.setEndSource(EMPLOYEE_WEB_SOURCE);
        session.setUpdatedAtUtc(nowUtc);
        AttendanceBreak saved = attendanceBreakRepository.saveAndFlush(attendanceBreak);
        auditLogService.record(
                employeeId,
                "ATTENDANCE_BREAK_ENDED",
                "ATTENDANCE_BREAK",
                saved.getId().toString(),
                before,
                snapshot(saved)
        );
        return toResponse(session, now);
    }

    private EmployeeAccount findActiveEmployee(Long employeeId) {
        EmployeeAccount employee = employeeAccountRepository.findById(employeeId)
                .orElseThrow(() -> new EmployeeNotFoundException(employeeId));
        if (employee.getRole() != EmployeeRole.EMPLOYEE || !employee.isActive()) {
            throw new EmployeeNotFoundException(employeeId);
        }
        return employee;
    }

    private EmployeeAccount lockActiveEmployee(Long employeeId) {
        EmployeeAccount employee = employeeAccountRepository.findByIdForUpdate(employeeId)
                .orElseThrow(() -> new EmployeeNotFoundException(employeeId));
        if (employee.getRole() != EmployeeRole.EMPLOYEE || !employee.isActive()) {
            throw new EmployeeNotFoundException(employeeId);
        }
        return employee;
    }

    private ZoneId companyZone() {
        if (companyTimeZone == null || companyTimeZone.isBlank()) {
            throw new AttendanceConfigurationException(
                    "Attendance is unavailable until the company timezone is configured."
            );
        }
        try {
            return ZoneId.of(companyTimeZone);
        } catch (DateTimeException exception) {
            throw new AttendanceConfigurationException("The configured company timezone is invalid.", exception);
        }
    }

    private AttendanceResponse notStarted(EmployeeAccount employee, LocalDate workday, ZoneId zone) {
        return new AttendanceResponse(
                null,
                employee.getId(),
                workday,
                null,
                null,
                zone.getId(),
                AttendanceState.NOT_STARTED,
                0,
                0,
                List.of()
        );
    }

    private AttendanceResponse toResponse(AttendanceSession session, Instant now) {
        List<AttendanceBreak> breakRecords =
                attendanceBreakRepository.findByAttendanceSession_IdOrderByStartedAtUtcAsc(session.getId());
        return toResponse(session, now, breakRecords);
    }

    private AttendanceResponse toResponse(
            AttendanceSession session,
            Instant now,
            List<AttendanceBreak> breakRecords
    ) {
        LocalDateTime throughUtc = session.getClockOutAtUtc() == null
                ? LocalDateTime.ofInstant(now, ZoneOffset.UTC)
                : session.getClockOutAtUtc();
        List<AttendanceBreakResponse> breakResponses = new ArrayList<>(breakRecords.size());
        Duration totalBreakDuration = Duration.ZERO;
        boolean onBreak = false;
        for (AttendanceBreak attendanceBreak : breakRecords) {
            LocalDateTime breakThroughUtc = attendanceBreak.getEndedAtUtc();
            if (breakThroughUtc == null || breakThroughUtc.isAfter(throughUtc)) {
                breakThroughUtc = throughUtc;
            }
            Duration breakDuration = nonNegativeDuration(attendanceBreak.getStartedAtUtc(), breakThroughUtc);
            totalBreakDuration = totalBreakDuration.plus(breakDuration);
            onBreak |= attendanceBreak.getEndedAtUtc() == null;
            breakResponses.add(new AttendanceBreakResponse(
                    attendanceBreak.getId(),
                    attendanceBreak.getStartedAtUtc(),
                    attendanceBreak.getEndedAtUtc(),
                    breakDuration.toSeconds()
            ));
        }

        Duration elapsedDuration = nonNegativeDuration(session.getClockInAtUtc(), throughUtc);
        long breakSeconds = totalBreakDuration.toSeconds();
        long workedSeconds = Math.max(0, elapsedDuration.minus(totalBreakDuration).toSeconds());
        AttendanceState state = session.getClockOutAtUtc() != null
                ? AttendanceState.COMPLETED
                : onBreak ? AttendanceState.ON_BREAK : AttendanceState.WORKING;
        return new AttendanceResponse(
                session.getId(),
                session.getEmployee().getId(),
                session.getWorkday(),
                session.getClockInAtUtc(),
                session.getClockOutAtUtc(),
                session.getTimezoneId(),
                state,
                workedSeconds,
                breakSeconds,
                List.copyOf(breakResponses)
        );
    }

    private Duration nonNegativeDuration(LocalDateTime start, LocalDateTime end) {
        Duration duration = Duration.between(start, end);
        return duration.isNegative() ? Duration.ZERO : duration;
    }

    private Map<String, Object> snapshot(AttendanceSession session) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("employeeId", session.getEmployee().getId());
        values.put("workday", session.getWorkday());
        values.put("clockInAtUtc", session.getClockInAtUtc());
        values.put("clockOutAtUtc", session.getClockOutAtUtc());
        values.put("timezoneId", session.getTimezoneId());
        values.put("clockInSource", session.getClockInSource());
        values.put("clockOutSource", session.getClockOutSource());
        values.put("needsReview", session.isNeedsReview());
        return values;
    }

    private Map<String, Object> snapshot(AttendanceBreak attendanceBreak) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("attendanceSessionId", attendanceBreak.getAttendanceSession().getId());
        values.put("employeeId", attendanceBreak.getEmployee().getId());
        values.put("startedAtUtc", attendanceBreak.getStartedAtUtc());
        values.put("endedAtUtc", attendanceBreak.getEndedAtUtc());
        values.put("startSource", attendanceBreak.getStartSource());
        values.put("endSource", attendanceBreak.getEndSource());
        return values;
    }
}
