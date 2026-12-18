package com.likers.ams.attendance;

import com.likers.ams.audit.AuditLogService;
import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.employee.EmployeeNotFoundException;
import com.likers.ams.attendance.api.AttendanceReviewSummaryResponse;
import com.likers.ams.attendance.api.TeamAttendanceItem;
import com.likers.ams.attendance.api.TeamAttendancePageResponse;
import com.likers.ams.notification.NotificationService;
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
    private static final int DEFAULT_GRACE_PERIOD_MINUTES = 10;

        // Auto-close threshold in minutes after shift end
        private static final int AUTO_CLOSE_THRESHOLD_MINUTES = 120; // 2 hours

    private final AttendanceSessionRepository attendanceSessionRepository;
    private final AttendanceBreakRepository attendanceBreakRepository;
    private final EmployeeAccountRepository employeeAccountRepository;
    private final ScheduleManagementService scheduleManagementService;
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
        this.taskTimerService = taskTimerService;
        this.auditLogService = auditLogService;
            this.notificationService = notificationService;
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

        @Transactional
        public AttendanceEvaluation reevaluateAttendance(
                AttendanceSession session,
                List<AttendanceBreak> breaks,
                LocalDateTime nowUtc
        ) {
            return evaluateAttendance(session, breaks, nowUtc);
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
        LocalTime localNow = LocalTime.ofInstant(now, zone);

                // Calculate late status at clock-in time
                boolean isLate = false;
                if (schedule.fixedStartTime() != null) {
                    int scheduledStartTime = schedule.fixedStartTime().getHour() * 60 + schedule.fixedStartTime().getMinute();
                    int gracePeriod = schedule.gracePeriodMinutes() != null ? schedule.gracePeriodMinutes() : DEFAULT_GRACE_PERIOD_MINUTES;
                    int lateThresholdTime = scheduledStartTime + gracePeriod;
                    int clockInTime = localNow.getHour() * 60 + localNow.getMinute();
                    isLate = clockInTime > lateThresholdTime;
                }

        AttendanceSession saved = new AttendanceSession();
                saved.setEmployee(employee);
                saved.setWorkday(workday);
                saved.setClockInAtUtc(nowUtc);
                saved.setTimezoneId(zone.getId());
                saved.setClockInSource(EMPLOYEE_WEB_SOURCE);
                saved.setNeedsReview(false);
                saved.setAttendanceDayStatus("PRESENT");
                        saved.setWasLate(isLate);
                saved.setCreatedAtUtc(nowUtc);
                saved.setUpdatedAtUtc(nowUtc);

                AttendanceSession session = attendanceSessionRepository.saveAndFlush(saved);

                if (isLate) {
                    notificationService.notifyEmployee(
                            employeeId,
                            "ATTENDANCE",
                            "Late Arrival Recorded",
                            "You clocked in at " + localNow + " which is beyond your scheduled start time with grace period.",
                            "ATTENDANCE_LATE:" + employeeId + ":" + saved.getWorkday()
                    );
                }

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
            return attendanceSessionRepository.findByEmployee_IdAndWorkday(employeeId, workday)
                    .filter(session -> session.getClockOutAtUtc() != null)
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

            // Evaluate attendance status and auto-close
            AttendanceEvaluation evaluation = evaluateAttendance(session, breaks, nowUtc);

            // Set auto-closed timestamp
            LocalDateTime autoClosedAtUtc = evaluation.isAutoClosed() ? nowUtc : null;
            session.setAutoClosedAtUtc(autoClosedAtUtc);
                        session.setAutoClosePolicyVersion(evaluation.policyVersion);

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

            // Record auto-close audit if applicable
            if (evaluation.isAutoClosed()) {
                            AttendanceDayStatus status = evaluation.attendanceStatus;
                auditLogService.record(
                        employeeId,
                        "ATTENDANCE_AUTO_CLOSED",
                        "ATTENDANCE_SESSION",
                        saved.getId().toString(),
                        before,
                        attendanceEvaluationSnapshot(saved, evaluation),
                                    "Auto-closed at " + nowInstant + "; status=" + status
                );
            }

            // Record attendance clocked out audit
            auditLogService.record(
                    employeeId,
                "ATTENDANCE_CLOCKED_OUT",
                "ATTENDANCE_SESSION",
                saved.getId().toString(),
                before,
                snapshot(saved)
        );

                            AttendanceDayStatus status = evaluation.attendanceStatus();

                            // Create in-app notification for half-day (late already notified at clock-in)
                            if (status == AttendanceDayStatus.HALF_DAY) {
                                notificationService.notifyEmployee(
                                        employeeId,
                                        "ATTENDANCE",
                                        "Half-Day Recorded",
                                        "Your worked hours today are less than half of your scheduled shift.",
                                        "ATTENDANCE_HALF_DAY:" + employeeId + ":" + session.getWorkday()
                                );
                            }

                            if (evaluation.isAutoClosed()) {
                                String reason = "";
                                if (status == AttendanceDayStatus.ABSENT) {
                                    reason = " No clock-in detected";
                                } else if (status == AttendanceDayStatus.HALF_DAY && session.isWasLate()) {
                                    reason = " Late arrival";
                                } else if (status == AttendanceDayStatus.HALF_DAY) {
                                    reason = " Half-day worked";
                    }
                                notificationService.notifyEmployee(
                                        employeeId,
                                        "ATTENDANCE",
                                        "Session Auto-Closed",
                                        "Your attendance for " + session.getWorkday() + " has been auto-closed" + reason + ".",
                                        "ATTENDANCE_AUTO_CLOSE:" + employeeId + ":" + session.getWorkday() + ":" + System.currentTimeMillis()
                                );
                            }

            return toResponse(saved, nowInstant, evaluation);
        }

        /**
         * Evaluates attendance status based on clock-in/out times, grace period, and policy thresholds.
         * Determines attendance state, whether review is needed, and auto-close behavior.
         */
        private AttendanceEvaluation evaluateAttendance(
                AttendanceSession session,
                List<AttendanceBreak> breaks,
                LocalDateTime nowUtc
        ) {
            LocalDateTime clockIn = session.getClockInAtUtc();
            LocalDateTime clockOut = nowUtc;

        // Get schedule for this employee on this workday
        ScheduleResponse schedule = scheduleManagementService.resolveForEmployeeWorkday(
                session.getEmployee().getId(),
                session.getWorkday()
        ).orElse(null);

                if (schedule == null) {
                                    // No schedule - flag for admin review instead of using fallback; no auto-close notification
                                    session.setNeedsReview(true);
                                    session.setReviewReason("No schedule assigned for this workday.");
                                    session.setAttendanceDayStatus(AttendanceDayStatus.NEEDS_REVIEW.name());
                    return new AttendanceEvaluation(
                                            AttendanceDayStatus.NEEDS_REVIEW,
                                            false,
                            false,
                            "No schedule assigned for this workday.",
                            "1.1",
                            0,
                            0
                    );
                }

        // Calculate half-day threshold from schedule: half of employee's scheduled shift
                // Never use hardcoded fallback - must have schedule with requiredMinutes
                if (schedule.requiredMinutes() == null) {
            // No required minutes configured - flag for review; no auto-close notification
            session.setNeedsReview(true);
            session.setReviewReason("Schedule missing requiredMinutes configuration.");
            session.setAttendanceDayStatus(AttendanceDayStatus.NEEDS_REVIEW.name());
                    return new AttendanceEvaluation(
                    AttendanceDayStatus.NEEDS_REVIEW,
                    false,
                            false,
                            "Schedule missing requiredMinutes configuration.",
                            "1.1",
                            0,
                            0
                    );
        }

                long halfDayThresholdSeconds = Duration.ofMinutes(schedule.requiredMinutes() / 2L).getSeconds();

            // Calculate elapsed time from clock-in to clock-out (excluding breaks)
            Duration elapsedDuration = Duration.between(clockIn, clockOut);
            long totalBreakDuration = Duration.ZERO.getSeconds();
            for (AttendanceBreak breakRecord : breaks) {
                if (breakRecord.getEndedAtUtc() != null) {
                    totalBreakDuration = totalBreakDuration +
                            Duration.between(breakRecord.getStartedAtUtc(), breakRecord.getEndedAtUtc()).getSeconds();
                }
            }
            long workedSeconds = elapsedDuration.minusSeconds(totalBreakDuration).getSeconds();
            workedSeconds = Math.max(0, workedSeconds);

                    // Use wasLate from database (calculated at clock-in), not recalculating at clock-out
                    boolean isLate = session.isWasLate();
            String reviewReason = null;

                if (isLate) {
                reviewReason = "Clock-in beyond grace period";
                }

        // Determine attendance state and auto-close
        String attendanceDayStatus = "PRESENT"; // default
        boolean isAutoClosed = false;

        long workedSecondsNoBreak = Math.max(0, workedSeconds);
        if (workedSecondsNoBreak <= 0) {
                // No work done - absent
            attendanceDayStatus = "ABSENT";
                isAutoClosed = true;
            } else if (isLate) {
                // Late arrival
            attendanceDayStatus = "LATE";
                isAutoClosed = true;
        } else if (workedSecondsNoBreak < halfDayThresholdSeconds) {
            // Less than half day worked - exactly half is NOT half-day
            attendanceDayStatus = "HALF_DAY";
                isAutoClosed = true;
            }

        // Determine if auto-close is needed (always false until scheduled job runs or clock-out)
        boolean shouldAutoCloseAtClockOut = isAutoClosed;

        // Persist attendance day status to database
        session.setAttendanceDayStatus(attendanceDayStatus);

            return new AttendanceEvaluation(
                AttendanceDayStatus.valueOf(attendanceDayStatus),
                    isLate,
                shouldAutoCloseAtClockOut,
                    reviewReason,
                "1.1", // current policy version
                    workedSeconds,
                    totalBreakDuration / 60
            );
    }

                /**
                 * Holds the result of attendance evaluation for use in clockOut.
                 */
                public record AttendanceEvaluation(
                        AttendanceDayStatus attendanceStatus,
                        boolean isLate,
                        boolean isAutoClosed,
                        String reviewReason,
                        String policyVersion,
                        long workedSeconds,
                        long breakMinutes
                ) {
                }

                /**
                 * Holds the result of clock-in evaluation for late detection.
                 */
                private record ClockInEvaluation(
                        AttendanceDayStatus attendanceStatus,
                        boolean isLate
                ) {
                }

                /**
                 * Evaluates attendance status at clock-in time for late detection.
                 */
                private ClockInEvaluation evaluateAttendanceAtClockIn(
                        AttendanceSession session,
                        ScheduleResponse schedule
                ) {
                    LocalDateTime clockIn = session.getClockInAtUtc();

                    // Determine late status: clock-in after scheduled start + grace period
                    boolean isLate = false;

                    // Use schedule's grace period with default 10 minutes
                    int gracePeriodMinutes = DEFAULT_GRACE_PERIOD_MINUTES;
                    if (schedule != null && schedule.gracePeriodMinutes() != null) {
                        gracePeriodMinutes = schedule.gracePeriodMinutes();
                    }

                    // Check if clock-in was late (beyond grace period from schedule's fixed start time)
                    if (schedule != null && schedule.fixedStartTime() != null) {
                        LocalTime scheduledStart = schedule.fixedStartTime();
                        int scheduledStartTime = scheduledStart.getHour() * 60 + scheduledStart.getMinute();
                        int lateThresholdTime = scheduledStartTime + gracePeriodMinutes;
                        int clockInTime = clockIn.getHour() * 60 + clockIn.getMinute();

                        if (clockInTime > lateThresholdTime) {
                            isLate = true;
                        }
                    }

                    AttendanceDayStatus status = isLate ? AttendanceDayStatus.LATE : AttendanceDayStatus.PRESENT;
                    return new ClockInEvaluation(status, isLate);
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
            values.put("isAutoClosed", evaluation.isAutoClosed);
            values.put("reviewReason", evaluation.reviewReason);
            values.put("policyVersion", evaluation.policyVersion);
            values.put("workedSeconds", evaluation.workedSeconds);
            values.put("breakMinutes", evaluation.breakMinutes);
            return values;
        }

        /**
         * Creates response with attendance evaluation data.
         */
        private AttendanceResponse toResponse(
                AttendanceSession session,
                Instant nowInstant,
                AttendanceEvaluation evaluation
        ) {
            List<AttendanceBreak> breakRecords =
                    attendanceBreakRepository.findByAttendanceSession_IdOrderByStartedAtUtcAsc(session.getId());
            return toResponse(session, nowInstant, breakRecords, evaluation);
        }

        /**
         * Creates response with attendance evaluation data.
         */
        private AttendanceResponse toResponse(
                AttendanceSession session,
                Instant nowInstant,
                List<AttendanceBreak> breakRecords,
                AttendanceEvaluation evaluation
        ) {
            LocalDateTime throughUtc = session.getClockOutAtUtc() == null
                    ? LocalDateTime.ofInstant(nowInstant, ZoneOffset.UTC)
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

            // Build response with evaluation data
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

        // Keep the existing toResponse methods for backward compatibility
        // ... (existing toResponse methods remain unchanged)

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
