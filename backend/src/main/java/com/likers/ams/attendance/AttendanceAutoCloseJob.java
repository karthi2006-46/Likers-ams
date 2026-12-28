package com.likers.ams.attendance;

import com.likers.ams.audit.AuditLogService;
import com.likers.ams.notification.NotificationService;
import com.likers.ams.task.TaskTimerService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * End-of-day auto close for BOTH FIXED and FLEXIBLE schedules (owner-confirmed
 * decision in OPEN_DECISIONS.md). Once the configured company-day close time
 * (23:59:59 by config) has passed for a workday, every still-open session of
 * that workday is closed at that exact local time, including catch-up after
 * downtime and on startup. Closed sessions are never touched, so running the
 * job twice changes nothing.
 *
 * <p>Session expiry, browser close and server shutdown never call this job:
 * they leave the session open until the end of the company day or the
 * employee's own sign-out.
 */
@Component
@ConditionalOnProperty(
        name = "ams.attendance.auto-close.enabled",
        havingValue = "true",
        matchIfMissing = false)
public class AttendanceAutoCloseJob implements ApplicationRunner {
    public static final String AUTO_CLOSE_SOURCE = "AUTO_CLOSE";
    public static final String POLICY_VERSION = "END_OF_DAY_AUTO_CLOSE_V1";

    private static final Logger log = LoggerFactory.getLogger(AttendanceAutoCloseJob.class);
    private static final String NOTIFICATION_KEY_PREFIX = "ATTENDANCE_AUTO_CLOSE:";

    private final AttendanceSessionRepository attendanceSessionRepository;
    private final AttendanceBreakRepository attendanceBreakRepository;
    private final AttendanceManagementService attendanceManagementService;
    private final TaskTimerService taskTimerService;
    private final AuditLogService auditLogService;
    private final NotificationService notificationService;
    private final Clock clock;
    private final ZoneId companyZone;
    private final LocalTime autoCloseTime;

    public AttendanceAutoCloseJob(
            AttendanceSessionRepository attendanceSessionRepository,
            AttendanceBreakRepository attendanceBreakRepository,
            AttendanceManagementService attendanceManagementService,
            TaskTimerService taskTimerService,
            AuditLogService auditLogService,
            NotificationService notificationService,
            Clock clock,
            @Value("${ams.company-time-zone:}") String companyTimeZone,
            @Value("${ams.attendance.auto-close.time:23:59:59}") String autoCloseTime
    ) {
        this.attendanceSessionRepository = attendanceSessionRepository;
        this.attendanceBreakRepository = attendanceBreakRepository;
        this.attendanceManagementService = attendanceManagementService;
        this.taskTimerService = taskTimerService;
        this.auditLogService = auditLogService;
        this.notificationService = notificationService;
        this.clock = clock;
        this.companyZone = ZoneId.of(companyTimeZone);
        this.autoCloseTime = LocalTime.parse(autoCloseTime);
    }

    @Override
    public void run(ApplicationArguments args) {
        closeExpiredSessions();
    }

    @Transactional
    @Scheduled(cron = "${ams.attendance.auto-close.cron:0 */1 * * * *}")
    public void closeExpiredSessions() {
        LocalDateTime nowUtc = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        List<AttendanceSession> openSessions = attendanceSessionRepository.findOpenSessionsNotAutoClosed();
        for (AttendanceSession session : openSessions) {
            if (session.getClockInAtUtc() == null || session.getWorkday() == null
                    || session.getAutoClosedAtUtc() != null) {
                continue;
            }
            LocalDateTime closeUtc = closeTimeUtc(session.getWorkday());
            if (nowUtc.isBefore(closeUtc)) {
                continue;
            }
            closeSession(session, closeUtc, nowUtc);
        }
    }

    private LocalDateTime closeTimeUtc(java.time.LocalDate workday) {
        return LocalDateTime.of(workday, autoCloseTime)
                .atZone(companyZone)
                .withZoneSameInstant(ZoneOffset.UTC)
                .toLocalDateTime();
    }

    private void closeSession(AttendanceSession session, LocalDateTime closeUtc, LocalDateTime nowUtc) {
        Long employeeId = session.getEmployee().getId();
        Map<String, Object> before = snapshot(session);

        // End the open break at the same moment (only if it belongs to this session).
        attendanceBreakRepository
                .findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(employeeId)
                .filter(openBreak -> openBreak.getAttendanceSession().getId().equals(session.getId()))
                .filter(openBreak -> !closeUtc.isBefore(openBreak.getStartedAtUtc()))
                .ifPresent(openBreak -> {
                    openBreak.setEndedAtUtc(closeUtc);
                    openBreak.setEndSource(AUTO_CLOSE_SOURCE);
                    attendanceBreakRepository.saveAndFlush(openBreak);
                });

        // Stop any running task timer at the same moment with AUTO_CLOSE reason.
        taskTimerService.stopForAutoClose(employeeId, session.getId(), closeUtc);

        session.setClockOutAtUtc(closeUtc);
        session.setClockOutSource(AUTO_CLOSE_SOURCE);
        session.setAutoClosedAtUtc(nowUtc);
        session.setAutoClosePolicyVersion(POLICY_VERSION);
        session.setUpdatedAtUtc(nowUtc);

        // Day-level evaluation across all sessions and breaks of the workday (FIXED and FLEXIBLE).
        List<AttendanceSession> daySessions = new java.util.ArrayList<>(
                attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(
                        employeeId, session.getWorkday()));
        if (daySessions.stream().noneMatch(candidate -> candidate.getId().equals(session.getId()))) {
            daySessions.add(session);
        }
        List<AttendanceBreak> dayBreaks = attendanceBreakRepository
                .findByAttendanceSession_IdInOrderByStartedAtUtcAsc(
                        daySessions.stream().map(AttendanceSession::getId).toList());
        AttendanceManagementService.AttendanceEvaluation evaluation =
                attendanceManagementService.reevaluateAttendance(session, dayBreaks, nowUtc);
        session.setAttendanceDayStatus(evaluation.attendanceStatus().name());
        if (!AttendanceDayStatus.NEEDS_REVIEW.equals(evaluation.attendanceStatus())) {
            // The day is completed, never INCOMPLETE, and stale INCOMPLETE review flags are cleared.
            session.setNeedsReview(false);
            session.setReviewReason(evaluation.reviewReason());
        }
        AttendanceSession saved = attendanceSessionRepository.saveAndFlush(session);

        auditLogService.record(
                employeeId,
                "ATTENDANCE_AUTO_CLOSED",
                "ATTENDANCE_SESSION",
                saved.getId().toString(),
                before,
                snapshot(saved),
                "End of company day"
        );

        // Stable key per employee and workday: duplicate runs never create another notification.
        notificationService.notifyEmployee(
                employeeId,
                "ATTENDANCE",
                "Attendance auto-closed",
                "Your attendance for " + saved.getWorkday() + " was closed automatically at "
                        + autoCloseTime.withSecond(0).withNano(0) + ".",
                NOTIFICATION_KEY_PREFIX + employeeId + ":" + saved.getWorkday()
        );
        log.info("Auto-closed attendance session {} for employee {} on {} at {} UTC",
                saved.getId(), employeeId, saved.getWorkday(), closeUtc);
    }

    private Map<String, Object> snapshot(AttendanceSession session) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("workday", session.getWorkday());
        values.put("clockInAtUtc", session.getClockInAtUtc());
        values.put("clockOutAtUtc", session.getClockOutAtUtc());
        values.put("clockOutSource", session.getClockOutSource());
        values.put("autoClosedAtUtc", session.getAutoClosedAtUtc());
        values.put("autoClosePolicyVersion", session.getAutoClosePolicyVersion());
        values.put("attendanceDayStatus", session.getAttendanceDayStatus());
        values.put("needsReview", session.isNeedsReview());
        values.put("reviewReason", session.getReviewReason());
        return values;
    }
}
