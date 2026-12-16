package com.likers.ams.attendance;

import com.likers.ams.attendance.AttendanceDayStatus;
import com.likers.ams.notification.NotificationService;
import com.likers.ams.schedule.ScheduleManagementService;
import com.likers.ams.schedule.api.ScheduleResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Optional;

@Component
@ConditionalOnProperty(
        name = "ams.attendance.auto-close.enabled",
        havingValue = "true",
        matchIfMissing = false)
public class AttendanceAutoCloseJob {
    private static final Logger log = LoggerFactory.getLogger(AttendanceAutoCloseJob.class);
    private final AttendanceSessionRepository attendanceSessionRepository;
    private final AttendanceBreakRepository attendanceBreakRepository;
    private final ScheduleManagementService scheduleManagementService;
    private final NotificationService notificationService;

    public AttendanceAutoCloseJob(
            AttendanceSessionRepository attendanceSessionRepository,
            AttendanceBreakRepository attendanceBreakRepository,
            ScheduleManagementService scheduleManagementService,
            NotificationService notificationService
    ) {
        this.attendanceSessionRepository = attendanceSessionRepository;
        this.attendanceBreakRepository = attendanceBreakRepository;
        this.scheduleManagementService = scheduleManagementService;
        this.notificationService = notificationService;
        log.warn(
                "AttendanceAutoCloseJob is ENABLED, but it conflicts with Attendance Policy v1.1: "
                        + "it closes open sessions at shift end instead of leaving them INCOMPLETE for review. "
                        + "Keep ams.attendance.auto-close.enabled=false unless the owner explicitly re-approves it."
        );
    }

    @Transactional
    @Scheduled(cron = "0 */1 * * * *")
    public void autoCloseOpenSessions() {
        // Run every minute to check for sessions needing auto-close
        ZonedDateTime now = ZonedDateTime.now(ZoneOffset.UTC);

        // Find sessions with clock-in but no clock-out that are not already auto-closed
        List<AttendanceSession> allOpen = attendanceSessionRepository.findOpenSessionsNotAutoClosed();

        for (AttendanceSession session : allOpen) {
            try {
                processSessionForAutoClose(session, now);
            } catch (Exception e) {
                System.err.println("Error auto-closing session " + session.getId() + ": " + e.getMessage());
            }
        }
    }

    private void processSessionForAutoClose(AttendanceSession session, ZonedDateTime now) {
        LocalDateTime clockIn = session.getClockInAtUtc();
        if (clockIn == null) {
            return;
        }

        LocalDate workday = session.getWorkday();
        if (workday == null) {
            return;
        }

        Long employeeId = session.getEmployee().getId();

        // Get employee's schedule for this workday
        ScheduleResponse schedule = scheduleManagementService.resolveForEmployeeWorkday(employeeId, workday)
                    .filter(ScheduleResponse::active)
                .orElse(null);

            if (schedule == null) {
                // No active schedule - flag for admin review instead of using fallback
                session.setNeedsReview(true);
                session.setReviewReason("No active schedule for auto-close.");
                attendanceSessionRepository.save(session);
                return;
        }

            // Must have fixedEndTime to calculate shift end
            if (schedule.fixedEndTime() == null) {
                session.setNeedsReview(true);
                session.setReviewReason("Schedule missing fixedEndTime for auto-close.");
                attendanceSessionRepository.save(session);
                return;
            }

            // Calculate shift end from schedule's fixed end time
            LocalDateTime shiftEnd = LocalDateTime.of(workday, schedule.fixedEndTime());

        // Auto-close 2 hours after shift end
        LocalDateTime autoCloseDeadline = shiftEnd.plusHours(2);

        if (now.toLocalDateTime().isAfter(autoCloseDeadline)) {
                // End any open break at scheduled end time before auto-closing
                Optional<AttendanceBreak> openBreakOpt = attendanceBreakRepository
                        .findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(employeeId);

                if (openBreakOpt.isPresent()) {
                    AttendanceBreak openBreak = openBreakOpt.get();
                    openBreak.setEndedAtUtc(shiftEnd);
                    openBreak.setEndSource("AUTO_CLOSE");
                    attendanceBreakRepository.save(openBreak);
            }

            // Get breaks for this session to calculate work duration
            List<AttendanceBreak> breaks = attendanceBreakRepository
                    .findByAttendanceSession_IdOrderByStartedAtUtcAsc(session.getId());

            // Calculate worked seconds
            long totalBreakMinutes = 0;
            for (AttendanceBreak br : breaks) {
                if (br.getStartedAtUtc() != null && br.getEndedAtUtc() != null) {
                    totalBreakMinutes += Duration.between(br.getStartedAtUtc(), br.getEndedAtUtc()).toMinutes();
                }
            }

            Duration totalWorkDuration = Duration.between(clockIn, shiftEnd);
            long workedMinutes = totalWorkDuration.toMinutes() - totalBreakMinutes;

            // Determine attendance status
            AttendanceDayStatus status;
            boolean isLate = session.isWasLate();

            if (workedMinutes <= 0) {
                status = AttendanceDayStatus.ABSENT;
            } else if (isLate) {
                status = AttendanceDayStatus.LATE;
            } else {
                status = AttendanceDayStatus.PRESENT;
            }

            // Set clock out time as scheduled end
            session.setClockOutAtUtc(shiftEnd);
            session.setAutoClosedAtUtc(now.toLocalDateTime());
            session.setAttendanceDayStatus(status.name());

            attendanceSessionRepository.save(session);

            // Create in-app notification for auto-close
            notificationService.notifyEmployee(
                    employeeId,
                    "ATTENDANCE",
                    "Session Auto-Closed",
                    "Your attendance for " + workday + " has been auto-closed due to forgotten clock-out.",
                    "ATTENDANCE_AUTO_CLOSE:" + employeeId + ":" + workday + ":" + System.currentTimeMillis()
            );
        }
    }
    
}