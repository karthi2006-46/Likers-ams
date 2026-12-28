package com.likers.ams.attendance;

import com.likers.ams.audit.AuditLogService;
import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.employee.EmployeeNotFoundException;
import com.likers.ams.attendance.api.AttendanceReviewSummaryResponse;
import com.likers.ams.attendance.api.TeamAttendanceItem;
import com.likers.ams.attendance.api.TeamAttendancePageResponse;
import com.likers.ams.holiday.HolidayRepository;
import com.likers.ams.leave.ScheduledLeaveRepository;
import com.likers.ams.notification.NotificationService;
import com.likers.ams.schedule.ScheduleManagementService;
import com.likers.ams.schedule.ScheduleType;
import com.likers.ams.schedule.api.ScheduleResponse;
import com.likers.ams.task.TaskTimerService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.DateTimeException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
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
        private static final String ADMIN_CORRECTION_SOURCE = "ADMIN_CORRECTION";
        private static final String SIGN_IN_SOURCE = "SIGN_IN";

    private final AttendanceSessionRepository attendanceSessionRepository;
    private final AttendanceBreakRepository attendanceBreakRepository;
    private final EmployeeAccountRepository employeeAccountRepository;
    private final ScheduleManagementService scheduleManagementService;
    private final ScheduledLeaveRepository scheduledLeaveRepository;
    private final HolidayRepository holidayRepository;
    private final AttendanceCalculationService calculationService;
    private final AttendanceCalendarService calendarService;
    private final AttendanceDayResultRepository attendanceDayResultRepository;
    private final TaskTimerService taskTimerService;
    private final AuditLogService auditLogService;
        private final NotificationService notificationService;
    private final Clock clock;
    private final String companyTimeZone;

    public AttendanceManagementService(
            AttendanceSessionRepository attendanceSessionRepository,
            AttendanceBreakRepository attendanceBreakRepository,
            EmployeeAccountRepository employeeAccountRepository,
            ScheduleManagementService scheduleManagementService,
            ScheduledLeaveRepository scheduledLeaveRepository,
            HolidayRepository holidayRepository,
            AttendanceCalculationService calculationService,
            AttendanceCalendarService calendarService,
            AttendanceDayResultRepository attendanceDayResultRepository,
            TaskTimerService taskTimerService,
            AuditLogService auditLogService,
                NotificationService notificationService,
            Clock clock,
            @Value("${ams.company-time-zone:}") String companyTimeZone
    ) {
        this.attendanceSessionRepository = attendanceSessionRepository;
        this.attendanceBreakRepository = attendanceBreakRepository;
        this.employeeAccountRepository = employeeAccountRepository;
        this.scheduleManagementService = scheduleManagementService;
        this.scheduledLeaveRepository = scheduledLeaveRepository;
        this.holidayRepository = holidayRepository;
        this.calculationService = calculationService;
        this.calendarService = calendarService;
        this.attendanceDayResultRepository = attendanceDayResultRepository;
        this.taskTimerService = taskTimerService;
        this.auditLogService = auditLogService;
            this.notificationService = notificationService;
        this.clock = clock;
        this.companyTimeZone = companyTimeZone;
    }

    @Transactional(readOnly = true)
    public AttendanceResponse today(Long employeeId) {
        EmployeeAccount employee = findActiveAccount(employeeId);
        Instant now = clock.instant();
        Optional<AttendanceSession> activeSession =
                attendanceSessionRepository.findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(employeeId);
        ZoneId zone;
        try {
            zone = companyZone();
        } catch (AttendanceConfigurationException exception) {
            // An already-active session can still be displayed using its persisted timezone.
            if (activeSession.isEmpty()) {
                throw exception;
            }
            zone = ZoneId.of(activeSession.get().getTimezoneId());
        }
        LocalDate workday = LocalDate.ofInstant(now, zone);
        if (activeSession.isPresent() && !activeSession.get().getWorkday().equals(workday)) {
            return toResponse(activeSession.get(), now);
        }

        List<AttendanceSession> sessions = new ArrayList<>(sessionsFor(employeeId, workday));
        if (activeSession.isPresent()
                && activeSession.get().getWorkday().equals(workday)
                && sessions.stream().noneMatch(candidate -> candidate.getId().equals(activeSession.get().getId()))) {
            sessions.add(activeSession.get());
        }
        ScheduleResponse schedule = scheduleFor(employeeId, workday);
        AttendanceDayType dayType = dayType(employeeId, workday, schedule);
        if (sessions.isEmpty()) {
            return notStarted(employee, workday, zone, schedule, dayType);
        }
        return toResponse(employeeId, sessions, schedule, dayType, now, zone);
    }

    /**
     * Employee history: the same session rows as before, plus one honest row for
     * each day in the range that has a persisted day result (for example ABSENT)
     * or a non-working calendar classification (leave, holiday, weekly off).
     * Only the signed-in employee's own id is ever queried.
     */
    @Transactional(readOnly = true)
    public Page<AttendanceResponse> history(Long employeeId, LocalDate from, LocalDate to, Pageable pageable) {
        findActiveAccount(employeeId);
        ZoneId zone = companyZone();
        LocalDate end = to == null ? LocalDate.ofInstant(clock.instant(), zone) : to;
        LocalDate start = from == null ? end.minusDays(29) : from;
        if (start.isAfter(end) || ChronoUnit.DAYS.between(start, end) > 365) {
            throw new AttendanceHistoryValidationException(
                    "Attendance history must be a valid date range of at most 366 days."
            );
        }

        Instant now = clock.instant();
        Map<LocalDate, List<AttendanceSession>> sessionsByDay = new LinkedHashMap<>();
        attendanceSessionRepository
                .findByEmployee_IdAndWorkdayBetweenOrderByWorkdayDesc(employeeId, start, end)
                .forEach(session -> sessionsByDay
                        .computeIfAbsent(session.getWorkday(), ignored -> new ArrayList<>())
                        .add(session));

        List<AttendanceResponse> combined = new ArrayList<>();
        for (LocalDate date = end; !date.isBefore(start); date = date.minusDays(1)) {
            List<AttendanceSession> daySessions = sessionsByDay.get(date);
            if (daySessions != null && !daySessions.isEmpty()) {
                for (AttendanceSession session : daySessions) {
                    combined.add(toResponse(session, now));
                }
                continue;
            }
            AttendanceDayResult dayResult = attendanceDayResultRepository
                    .findByEmployee_IdAndWorkday(employeeId, date)
                    .orElse(null);
            ScheduleResponse schedule = scheduleFor(employeeId, date);
            AttendanceDayType dayType = dayType(employeeId, date, schedule);
            if (dayResult == null && dayType == AttendanceDayType.WORKING_DAY) {
                continue;
            }
            combined.add(dayWithoutSession(employeeId, date, zone, schedule, dayType, dayResult, now));
        }

        int offset = (int) Math.min(pageable.getOffset(), combined.size());
        int limit = Math.min(offset + pageable.getPageSize(), combined.size());
        return new PageImpl<>(combined.subList(offset, limit), pageable, combined.size());
    }

    @Transactional(readOnly = true)
    public TeamAttendancePageResponse teamState(Pageable pageable) {
        ZoneId zone = companyZone();
        Instant now = clock.instant();
        LocalDate workday = LocalDate.ofInstant(now, zone);
        Page<EmployeeAccount> employees =
                employeeAccountRepository.findByRoleAndActiveTrue(EmployeeRole.EMPLOYEE, pageable);
        List<Long> employeeIds = employees.getContent().stream().map(EmployeeAccount::getId).toList();
        Map<Long, List<AttendanceSession>> sessionsByEmployee = new LinkedHashMap<>();
        if (!employeeIds.isEmpty()) {
            attendanceSessionRepository.findByWorkdayAndEmployee_IdIn(workday, employeeIds)
                    .forEach(session -> sessionsByEmployee
                            .computeIfAbsent(session.getEmployee().getId(), ignored -> new ArrayList<>())
                            .add(session));
            attendanceSessionRepository.findByEmployee_IdInAndClockOutAtUtcIsNull(employeeIds)
                    .forEach(session -> sessionsByEmployee
                            .computeIfAbsent(session.getEmployee().getId(), ignored -> new ArrayList<>())
                            .add(session));
        }

        Page<TeamAttendanceItem> teamPage = employees.map(employee -> {
            List<AttendanceSession> daySessions = sessionsByEmployee.get(employee.getId());
            AttendanceResponse attendance;
            if (daySessions == null || daySessions.isEmpty()) {
                attendance = notStarted(employee, workday, zone, null, AttendanceDayType.WORKING_DAY);
            } else {
                List<AttendanceSession> distinct = daySessions.stream()
                        .collect(java.util.stream.Collectors.toMap(
                                AttendanceSession::getId, s -> s, (first, second) -> first, LinkedHashMap::new))
                        .values().stream()
                        .sorted(java.util.Comparator.comparing(AttendanceSession::getClockInAtUtc))
                        .toList();
                ScheduleResponse schedule = scheduleFor(employee.getId(), workday);
                attendance = toResponse(
                        employee.getId(),
                        distinct,
                        schedule,
                        dayType(employee.getId(), workday, schedule),
                        now,
                        zone
                );
            }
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

        @Transactional
        public AttendanceEvaluation reevaluateAttendance(
                AttendanceSession session,
                List<AttendanceBreak> breaks,
                LocalDateTime nowUtc
        ) {
            List<AttendanceSession> daySessions = new ArrayList<>(sessionsFor(
                    session.getEmployee().getId(), session.getWorkday()));
            if (daySessions.stream().noneMatch(candidate -> candidate.getId().equals(session.getId()))) {
                daySessions.add(session);
            }
            return evaluateAttendance(session, daySessions, breaks, nowUtc);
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
                .map(session -> buildResponse(
                        session.getEmployee().getId(),
                        List.of(session),
                        breaksBySession.getOrDefault(session.getId(), List.of()),
                        null,
                        AttendanceDayType.WORKING_DAY,
                        now,
                        ZoneId.of(session.getTimezoneId())
                ))
                .toList();
    }

    @Transactional
    public AttendanceResponse clockIn(Long employeeId) {
        EmployeeAccount employee = lockActiveAccount(employeeId);
        ZoneId zone = companyZone();
        Instant now = clock.instant();
        LocalDate workday = LocalDate.ofInstant(now, zone);

        ScheduleResponse schedule = scheduleFor(employeeId, workday);
        if (schedule == null) {
            throw new AttendanceConflictException("No active schedule is assigned for this workday.");
        }
        if (!schedule.workingDays().contains(workday.getDayOfWeek().getValue())) {
            throw new AttendanceConflictException("This date is not a scheduled working day.");
        }

        // No overlapping sessions: an open session blocks any new clock-in.
        Optional<AttendanceSession> openSession = attendanceSessionRepository
                .findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(employeeId);
        if (openSession.isPresent()) {
            AttendanceSession open = openSession.get();
            if (schedule.scheduleType() == ScheduleType.FIXED && open.getWorkday().equals(workday)) {
                // FIXED: already has an open session for today - no-op (one session per workday).
                return toResponse(open, now);
            }
            throw new AttendanceConflictException("An attendance session is already active.");
        }

        List<AttendanceSession> sessionsToday = sessionsFor(employeeId, workday);
        if (schedule.scheduleType() == ScheduleType.FIXED && !sessionsToday.isEmpty()) {
            // FIXED: one session per workday; a later sign-in the same day never clocks in again.
            return toResponse(sessionsToday.get(0), now);
        }
        // FLEXIBLE: no open session, safe to open a new session for this workday.

        AttendanceDayType dayType = dayType(employeeId, workday, schedule);
        if (dayType == AttendanceDayType.LEAVE) {
            throw new AttendanceConflictException("Today is leave; clock-in is not allowed.");
        }
        AttendanceSession saved = createSession(employee, workday, zone, schedule, dayType, EMPLOYEE_WEB_SOURCE, now);
        return toResponse(employeeId, List.of(saved), schedule, dayType, now, zone);
    }

    /**
     * Automatic clock-in for a successful sign-in (Policy 4.1). Idempotent:
     * an open session, a fixed-shift session for the day, or a leave day makes
     * it a no-op. {@code retryOnly} is used by dashboard retries and never
     * starts a second session after an earlier one was closed the same day.
     */
    @Transactional
    public void signIn(Long employeeId, boolean retryOnly) {
        EmployeeAccount employee = employeeAccountRepository.findByIdForUpdate(employeeId)
                .orElseThrow(() -> new EmployeeNotFoundException(employeeId));
        if (!employee.isActive()) {
            throw new EmployeeNotFoundException(employeeId);
        }
        ZoneId zone = companyZone();
        Instant now = clock.instant();
        LocalDate workday = LocalDate.ofInstant(now, zone);

        if (attendanceSessionRepository
                .findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(employeeId)
                .isPresent()) {
            return;
        }
        ScheduleResponse schedule = scheduleFor(employeeId, workday);
        if (employee.getRole() == EmployeeRole.ADMIN && schedule == null) {
            // Admin accounts do not auto clock-in without a schedule.
            return;
        }
        AttendanceDayType dayType = dayType(employeeId, workday, schedule);
        if (dayType == AttendanceDayType.LEAVE) {
            return;
        }
        List<AttendanceSession> sessionsToday = sessionsFor(employeeId, workday);
        boolean fixedShift = schedule == null || schedule.scheduleType() == ScheduleType.FIXED;
        if (!sessionsToday.isEmpty() && (fixedShift || retryOnly)) {
            return;
        }
        createSession(employee, workday, zone, schedule, dayType, SIGN_IN_SOURCE, now);
    }

    /**
     * Manual sign-out (Policy 4.1). Closes the open session if there is one;
     * does nothing otherwise. Rejected while a break is active (Policy 4.4).
     */
    @Transactional
    public void signOut(Long employeeId) {
        lockActiveAccount(employeeId);
        if (attendanceSessionRepository
                .findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(employeeId)
                .isEmpty()) {
            return;
        }
        clockOut(employeeId);
    }

    private AttendanceSession createSession(
            EmployeeAccount employee,
            LocalDate workday,
            ZoneId zone,
            ScheduleResponse schedule,
            AttendanceDayType dayType,
            String source,
            Instant now
    ) {
        LocalDateTime nowUtc = LocalDateTime.ofInstant(now, ZoneOffset.UTC);
        boolean needsReview = schedule == null;
        var late = calculationService.lateResult(schedule, dayType, nowUtc, zone);
        AttendanceSession session = new AttendanceSession();
        session.setEmployee(employee);
        session.setWorkday(workday);
        session.setClockInAtUtc(nowUtc);
        session.setTimezoneId(zone.getId());
        session.setClockInSource(source);
        session.setNeedsReview(needsReview);
        session.setReviewReason(needsReview ? "No active schedule" : null);
        session.setWasLate(late.late());
        session.setAttendanceDayStatus(
                needsReview
                        ? AttendanceDayStatus.NEEDS_REVIEW.name()
                        : late.late() ? AttendanceDayStatus.LATE.name() : AttendanceDayStatus.PRESENT.name()
        );
        session.setCreatedAtUtc(nowUtc);
        session.setUpdatedAtUtc(nowUtc);
        AttendanceSession saved = attendanceSessionRepository.saveAndFlush(session);

        auditLogService.record(
                employee.getId(),
                "ATTENDANCE_CLOCKED_IN",
                "ATTENDANCE_SESSION",
                saved.getId().toString(),
                null,
                snapshot(saved)
        );
        if (late.late()) {
            LocalTime localNow = LocalTime.ofInstant(now, zone);
            notificationService.notifyEmployee(
                    employee.getId(),
                    "ATTENDANCE",
                    "Late Arrival Recorded",
                    "You clocked in at " + localNow + ", beyond your shift start plus the configured grace period.",
                    "ATTENDANCE_LATE:" + employee.getId() + ":" + workday
            );
        }
        return saved;
    }

    @Transactional
    public AttendanceResponse clockOut(Long employeeId) {
        lockActiveAccount(employeeId);
            Instant nowInstant = clock.instant();
            LocalDateTime nowUtc = LocalDateTime.ofInstant(nowInstant, ZoneOffset.UTC);

            Optional<AttendanceSession> activeSession = attendanceSessionRepository
                    .findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(employeeId);

            // Determine workday and timezone: use active session's timezone if available, otherwise company zone
            ZoneId zone;
            LocalDate workday;
            if (activeSession.isPresent()) {
                zone = ZoneId.of(activeSession.get().getTimezoneId());
                workday = LocalDate.ofInstant(nowInstant, zone);
            } else {
                zone = companyZone();
                workday = LocalDate.ofInstant(nowInstant, zone);
            }

        if (activeSession.isEmpty()) {
                // No active session - check for already-closed session to return status
            return sessionsFor(employeeId, workday).stream()
                    .filter(session -> session.getClockOutAtUtc() != null)
                    .max(java.util.Comparator.comparing(AttendanceSession::getClockInAtUtc))
                        .map(session -> toResponse(session, nowInstant))
                    .orElseThrow(() -> new AttendanceConflictException(
                            "There is no active attendance session to clock out."
                    ));
        }

        AttendanceSession session = activeSession.get();

            // Check for active break
        if (attendanceBreakRepository
                .findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(employeeId)
                .isPresent()) {
            throw new AttendanceConflictException("End the active break before Clock Out.");
        }

            // Get breaks for this session
        List<AttendanceBreak> breaks =
                attendanceBreakRepository.findByAttendanceSession_IdOrderByStartedAtUtcAsc(session.getId());

            // Validate clock out after last break
        if (!breaks.isEmpty()) {
            LocalDateTime lastBreakEnd = breaks.getLast().getEndedAtUtc();
            if (lastBreakEnd == null || nowUtc.isBefore(lastBreakEnd)) {
                throw new AttendanceConflictException("Clock Out must occur after the last break.");
            }
        }

            // Validate clock out after clock in
            if (!nowUtc.isAfter(session.getClockInAtUtc())) {
                throw new AttendanceConflictException("Clock Out must occur after Clock In.");
            }

            // Stop task timer
        taskTimerService.stopForClockOut(employeeId, session.getId(), nowUtc);

        // Gather all sessions of the day so day-level evaluation reflects every session.
        List<AttendanceSession> daySessions = new ArrayList<>(sessionsFor(employeeId, session.getWorkday()));
        if (daySessions.stream().noneMatch(candidate -> candidate.getId().equals(session.getId()))) {
            daySessions.add(session);
        }

            // Evaluate attendance status and auto-close (day-level metrics across all sessions).
            AttendanceEvaluation evaluation = evaluateAttendance(session, daySessions, breaks, nowUtc);

            // Set clock out timestamp and source
        Map<String, Object> before = snapshot(session);
        session.setClockOutAtUtc(nowUtc);
        session.setClockOutSource(EMPLOYEE_WEB_SOURCE);
                        session.setNeedsReview(session.isNeedsReview());
                        session.setReviewReason(evaluation.reviewReason);
        session.setUpdatedAtUtc(nowUtc);

        AttendanceSession saved = attendanceSessionRepository.saveAndFlush(session);

            // Record attendance evaluation audit
        auditLogService.record(
                employeeId,
                    "ATTENDANCE_EVALUATED",
                    "ATTENDANCE_SESSION",
                    saved.getId().toString(),
                    before,
                    attendanceEvaluationSnapshot(saved, evaluation),
                                evaluation.reviewReason
            );

            // Record attendance clocked out audit
            auditLogService.record(
                    employeeId,
                "ATTENDANCE_CLOCKED_OUT",
                "ATTENDANCE_SESSION",
                saved.getId().toString(),
                before,
                snapshot(saved)
        );

            ScheduleResponse schedule = scheduleFor(employeeId, session.getWorkday());
            return toResponse(
                    employeeId,
                    daySessions,
                    schedule,
                    dayType(employeeId, session.getWorkday(), schedule),
                    nowInstant,
                    ZoneId.of(session.getTimezoneId())
            );
        }

        /**
         * Evaluates attendance status based on clock-in/out times, grace period, and policy thresholds.
         * Determines attendance state, whether review is needed, and auto-close behavior.
         */
        private AttendanceEvaluation evaluateAttendance(
                AttendanceSession session,
                List<AttendanceSession> daySessions,
                List<AttendanceBreak> breaks,
                LocalDateTime nowUtc
        ) {
        // Get schedule for this employee on this workday
        ScheduleResponse schedule = scheduleFor(session.getEmployee().getId(), session.getWorkday());

                if (schedule == null) {
                                    // No schedule - flag for admin review instead of using fallback; no auto-close notification
                                    session.setNeedsReview(true);
                                    session.setReviewReason("No schedule assigned for this workday.");
                                    session.setAttendanceDayStatus(AttendanceDayStatus.NEEDS_REVIEW.name());
                    return new AttendanceEvaluation(
                                            AttendanceDayStatus.NEEDS_REVIEW,
                                            false,
                            "No schedule assigned for this workday.",
                            "1.1",
                            0,
                            0
                    );
                }

        // Single source of day math: login, breaks, net work, late, shortfall, overtime.
        // Day-level metrics span all sessions of the workday (flexible may have several).
        AttendanceMetrics metrics = calculationService.calculate(
                schedule,
                AttendanceDayType.WORKING_DAY,
                daySessions,
                breaks,
                ZoneId.of(session.getTimezoneId()),
                nowUtc.toInstant(ZoneOffset.UTC)
        );

            boolean isLate = metrics.late();
            String reviewReason = isLate ? "Clock-in beyond grace period" : null;

        String attendanceDayStatus = isLate ? "LATE" : "PRESENT";
        if (metrics.netWorkSeconds() <= 0) {
            attendanceDayStatus = "ABSENT";
        }

        session.setAttendanceDayStatus(attendanceDayStatus);

            return new AttendanceEvaluation(
                AttendanceDayStatus.valueOf(attendanceDayStatus),
                    isLate,
                    reviewReason,
                "1.1", // current policy version
                    metrics.netWorkSeconds(),
                    metrics.breakSeconds() / 60
            );
    }

                /**
                 * Holds the result of attendance evaluation for use in clockOut.
                 */
                public record AttendanceEvaluation(
                        AttendanceDayStatus attendanceStatus,
                        boolean isLate,
                        String reviewReason,
                        String policyVersion,
                        long workedSeconds,
                        long breakMinutes
                ) {
                }

        /**
         * Creates an audit snapshot for attendance evaluation.
         */
        private Map<String, Object> attendanceEvaluationSnapshot(
                AttendanceSession session,
                AttendanceEvaluation evaluation
        ) {
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("attendanceStatus", evaluation.attendanceStatus.name());
            values.put("isLate", evaluation.isLate);
            values.put("reviewReason", evaluation.reviewReason);
            values.put("policyVersion", evaluation.policyVersion);
            values.put("workedSeconds", evaluation.workedSeconds);
            values.put("breakMinutes", evaluation.breakMinutes);
            return values;
        }

        // Keep the existing toResponse methods for backward compatibility
        // ... (existing toResponse methods remain unchanged)

    @Transactional
    public AttendanceResponse startBreak(Long employeeId) {
        EmployeeAccount employee = lockActiveAccount(employeeId);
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
        lockActiveAccount(employeeId);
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

    private EmployeeAccount findActiveAccount(Long employeeId) {
        EmployeeAccount employee = employeeAccountRepository.findById(employeeId)
                .orElseThrow(() -> new EmployeeNotFoundException(employeeId));
        if (!employee.isActive()) {
            throw new EmployeeNotFoundException(employeeId);
        }
        return employee;
    }

    private EmployeeAccount lockActiveAccount(Long employeeId) {
        EmployeeAccount employee = employeeAccountRepository.findByIdForUpdate(employeeId)
                .orElseThrow(() -> new EmployeeNotFoundException(employeeId));
        if (!employee.isActive()) {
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

    private AttendanceResponse notStarted(
            EmployeeAccount employee,
            LocalDate workday,
            ZoneId zone,
            ScheduleResponse schedule,
            AttendanceDayType dayType
    ) {
        AttendanceMetrics metrics = calculationService.calculate(
                schedule, dayType, List.of(), List.of(), zone, clock.instant());
        AttendanceDayStatus dayResult = dayResultStatus(employee.getId(), workday);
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
                List.of(),
                dayType,
                metrics,
                scheduleType(schedule),
                shiftStartTime(schedule),
                shiftEndTime(schedule),
                shiftSeconds(schedule),
                false,
                dayResult == AttendanceDayStatus.NEEDS_REVIEW,
                dayResult
        );
    }

    private AttendanceResponse toResponse(AttendanceSession session, Instant now) {
        Long employeeId = session.getEmployee().getId();
        ScheduleResponse schedule = scheduleFor(employeeId, session.getWorkday());
        AttendanceDayType dayType = dayType(employeeId, session.getWorkday(), schedule);
        return toResponse(
                employeeId,
                List.of(session),
                schedule,
                dayType,
                now,
                ZoneId.of(session.getTimezoneId())
        );
    }

    /**
     * Builds the day-level response from all of the day's sessions. Every total
     * comes from the shared calculation service.
     */
    private AttendanceResponse toResponse(
            Long employeeId,
            List<AttendanceSession> sessions,
            ScheduleResponse schedule,
            AttendanceDayType dayType,
            Instant now,
            ZoneId zone
    ) {
        List<AttendanceBreak> breakRecords = sessions.size() == 1
                ? attendanceBreakRepository
                        .findByAttendanceSession_IdOrderByStartedAtUtcAsc(sessions.get(0).getId())
                : attendanceBreakRepository.findByAttendanceSession_IdInOrderByStartedAtUtcAsc(
                        sessions.stream().map(AttendanceSession::getId).toList());
        return buildResponse(employeeId, sessions, breakRecords, schedule, dayType, now, zone);
    }

    private AttendanceResponse buildResponse(
            Long employeeId,
            List<AttendanceSession> sessions,
            List<AttendanceBreak> breakRecords,
            ScheduleResponse schedule,
            AttendanceDayType dayType,
            Instant now,
            ZoneId zone
    ) {
        AttendanceMetrics metrics = calculationService.calculate(schedule, dayType, sessions, breakRecords, zone, now);

        LocalDateTime nowUtc = LocalDateTime.ofInstant(now, ZoneOffset.UTC);
        AttendanceSession display = sessions.stream()
                .filter(session -> session.getClockOutAtUtc() == null)
                .reduce((first, second) -> second)
                .orElse(sessions.get(sessions.size() - 1));
        boolean onBreak = breakRecords.stream()
                .anyMatch(attendanceBreak -> attendanceBreak.getEndedAtUtc() == null
                        && attendanceBreak.getAttendanceSession().getId().equals(display.getId()));
        boolean anyOpen = sessions.stream().anyMatch(session -> session.getClockOutAtUtc() == null);
        AttendanceState state = anyOpen
                ? (onBreak ? AttendanceState.ON_BREAK : AttendanceState.WORKING)
                : AttendanceState.COMPLETED;

        List<AttendanceBreakResponse> breakResponses = new ArrayList<>(breakRecords.size());
        for (AttendanceBreak attendanceBreak : breakRecords) {
            LocalDateTime sessionThrough = attendanceBreak.getAttendanceSession().getClockOutAtUtc() == null
                    ? nowUtc
                    : attendanceBreak.getAttendanceSession().getClockOutAtUtc();
            long durationSeconds = calculationService.breakSeconds(attendanceBreak, sessionThrough, nowUtc);
            breakResponses.add(new AttendanceBreakResponse(
                    attendanceBreak.getId(),
                    attendanceBreak.getStartedAtUtc(),
                    attendanceBreak.getEndedAtUtc(),
                    durationSeconds
            ));
        }

        LocalDateTime dayClockIn = sessions.stream()
                .map(AttendanceSession::getClockInAtUtc)
                .min(LocalDateTime::compareTo)
                .orElse(null);
        LocalDateTime dayClockOut = anyOpen
                ? null
                : sessions.stream()
                        .map(AttendanceSession::getClockOutAtUtc)
                        .filter(java.util.Objects::nonNull)
                        .max(LocalDateTime::compareTo)
                        .orElse(null);
        AttendanceDayStatus dayResult = dayResultStatus(employeeId, display.getWorkday());

        return new AttendanceResponse(
                display.getId(),
                employeeId,
                display.getWorkday(),
                dayClockIn,
                dayClockOut,
                display.getTimezoneId(),
                state,
                metrics.netWorkSeconds(),
                metrics.breakSeconds(),
                List.copyOf(breakResponses),
                dayType,
                metrics,
                scheduleType(schedule),
                shiftStartTime(schedule),
                shiftEndTime(schedule),
                shiftSeconds(schedule),
                incomplete(sessions),
                needsReview(sessions) || dayResult == AttendanceDayStatus.NEEDS_REVIEW,
                dayResult
        );
    }

    private AttendanceResponse dayWithoutSession(
            Long employeeId,
            LocalDate workday,
            ZoneId zone,
            ScheduleResponse schedule,
            AttendanceDayType dayType,
            AttendanceDayResult dayResult,
            Instant now
    ) {
        AttendanceMetrics metrics = calculationService.calculate(
                schedule, dayType, List.of(), List.of(), zone, now);
        AttendanceDayStatus status = dayResult != null
                ? dayResult.getAttendanceStatus()
                : switch (dayType) {
                    case LEAVE -> AttendanceDayStatus.ON_LEAVE;
                    case HOLIDAY -> AttendanceDayStatus.HOLIDAY;
                    case WEEKLY_OFF -> AttendanceDayStatus.WEEKLY_OFF;
                    case WORKING_DAY -> null;
                };
        return new AttendanceResponse(
                null,
                employeeId,
                workday,
                null,
                null,
                zone.getId(),
                AttendanceState.NOT_STARTED,
                0,
                0,
                List.of(),
                dayType,
                metrics,
                scheduleType(schedule),
                shiftStartTime(schedule),
                shiftEndTime(schedule),
                shiftSeconds(schedule),
                false,
                status == AttendanceDayStatus.NEEDS_REVIEW,
                status
        );
    }

    private AttendanceDayStatus dayResultStatus(Long employeeId, LocalDate workday) {
        return attendanceDayResultRepository.findByEmployee_IdAndWorkday(employeeId, workday)
                .map(AttendanceDayResult::getAttendanceStatus)
                .orElse(null);
    }

    private static boolean incomplete(List<AttendanceSession> sessions) {
        return sessions.stream().anyMatch(session ->
                "INCOMPLETE".equals(session.getAttendanceDayStatus()));
    }

    private static boolean needsReview(List<AttendanceSession> sessions) {
        return sessions.stream().anyMatch(AttendanceSession::isNeedsReview);
    }

    private static ScheduleType scheduleType(ScheduleResponse schedule) {
        return schedule == null ? null : schedule.scheduleType();
    }

    private static LocalTime shiftStartTime(ScheduleResponse schedule) {
        return schedule != null && schedule.scheduleType() == ScheduleType.FIXED
                ? schedule.fixedStartTime()
                : null;
    }

    private static LocalTime shiftEndTime(ScheduleResponse schedule) {
        return schedule != null && schedule.scheduleType() == ScheduleType.FIXED
                ? schedule.fixedEndTime()
                : null;
    }

    private static long shiftSeconds(ScheduleResponse schedule) {
        if (schedule == null) {
            return 0;
        }
        if (schedule.scheduleType() == ScheduleType.FIXED
                && schedule.fixedStartTime() != null
                && schedule.fixedEndTime() != null) {
            long seconds = Duration.between(
                    schedule.fixedStartTime(), schedule.fixedEndTime()).toSeconds();
            return seconds < 0 ? seconds + Duration.ofDays(1).toSeconds() : seconds;
        }
        return schedule.requiredMinutes() == null ? 0 : schedule.requiredMinutes() * 60L;
    }

    private List<AttendanceSession> sessionsFor(Long employeeId, LocalDate workday) {
        return attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(employeeId, workday);
    }

    private ScheduleResponse scheduleFor(Long employeeId, LocalDate workday) {
        return calendarService.scheduleFor(employeeId, workday);
    }

    private AttendanceDayType dayType(Long employeeId, LocalDate workday, ScheduleResponse schedule) {
        return calendarService.dayType(employeeId, workday, schedule);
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
            values.put("autoClosedAtUtc", session.getAutoClosedAtUtc());
            values.put("autoClosePolicyVersion", session.getAutoClosePolicyVersion());
        values.put("needsReview", session.isNeedsReview());
            values.put("reviewReason", session.getReviewReason());
            values.put("attendanceDayStatus", session.getAttendanceDayStatus());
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
