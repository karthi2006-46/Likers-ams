package com.likers.ams.attendance;

import com.likers.ams.notification.NotificationService;
import com.likers.ams.schedule.api.ScheduleResponse;
import com.likers.ams.settings.BusinessSettings;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Optional;

/**
 * Policy 4.8: a session still open past the admin-configured cutoff is marked
 * INCOMPLETE and flagged for review. It never assumes or writes a clock-out
 * time. With no cutoff configured (Business Settings default) nothing happens.
 */
@Service
public class AttendanceIncompleteService {
    private static final Logger log = LoggerFactory.getLogger(AttendanceIncompleteService.class);
    static final String INCOMPLETE_STATUS = "INCOMPLETE";

    private final AttendanceSessionRepository attendanceSessionRepository;
    private final AttendanceBreakRepository attendanceBreakRepository;
    private final AttendanceCalendarService calendarService;
    private final BusinessSettings businessSettings;
    private final NotificationService notificationService;
    private final Clock clock;
    private final String companyTimeZone;

    public AttendanceIncompleteService(
            AttendanceSessionRepository attendanceSessionRepository,
            AttendanceBreakRepository attendanceBreakRepository,
            AttendanceCalendarService calendarService,
            BusinessSettings businessSettings,
            NotificationService notificationService,
            Clock clock,
            @Value("${ams.company-time-zone:}") String companyTimeZone
    ) {
        this.attendanceSessionRepository = attendanceSessionRepository;
        this.attendanceBreakRepository = attendanceBreakRepository;
        this.calendarService = calendarService;
        this.businessSettings = businessSettings;
        this.notificationService = notificationService;
        this.clock = clock;
        this.companyTimeZone = companyTimeZone;
    }

    @Scheduled(cron = "${ams.attendance.incomplete-check.cron:0 */5 * * * *}")
    @Transactional
    public void detectIncompleteSessions() {
        Optional<Integer> cutoffMinutes = businessSettings.missingSignOutCutoffMinutes();
        if (cutoffMinutes.isEmpty()) {
            return;
        }
        ZoneId zone = ZoneId.of(companyTimeZone);
        LocalDateTime nowLocal = LocalDateTime.ofInstant(clock.instant(), zone);
        LocalDateTime nowUtc = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);

        for (AttendanceSession session : attendanceSessionRepository.findByClockOutAtUtcIsNull()) {
            if (INCOMPLETE_STATUS.equals(session.getAttendanceDayStatus()) && session.isNeedsReview()) {
                continue;
            }
            Long employeeId = session.getEmployee().getId();
            ScheduleResponse schedule = calendarService.scheduleFor(employeeId, session.getWorkday());
            LocalDateTime deadline = deadline(session, schedule, cutoffMinutes.get(), zone);
            if (!nowLocal.isAfter(deadline)) {
                continue;
            }

            session.setAttendanceDayStatus(INCOMPLETE_STATUS);
            session.setNeedsReview(true);
            session.setReviewReason("Missing sign-out");
            session.setUpdatedAtUtc(nowUtc);
            attendanceSessionRepository.saveAndFlush(session);
            log.info("Marked attendance session {} INCOMPLETE for employee {}", session.getId(), employeeId);

            notificationService.notifyEmployee(
                    employeeId,
                    "ATTENDANCE",
                    "Missing sign-out",
                    "Your attendance for " + session.getWorkday()
                            + " is still open. Submit a correction request with a reason.",
                    "MISSING_SIGN_OUT:" + employeeId + ":" + session.getWorkday()
            );

            Optional<AttendanceBreak> openBreak = attendanceBreakRepository
                    .findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(employeeId);
            if (openBreak.isPresent()
                    && openBreak.get().getAttendanceSession().getId().equals(session.getId())) {
                session.setReviewReason("Missing sign-out; unfinished break");
                notificationService.notifyEmployee(
                        employeeId,
                        "ATTENDANCE",
                        "Unfinished break",
                        "Your break is still running. End it or submit a correction request.",
                        "UNFINISHED_BREAK:" + employeeId + ":" + session.getWorkday()
                );
            }
        }
    }

    private LocalDateTime deadline(
            AttendanceSession session,
            ScheduleResponse schedule,
            int cutoffMinutes,
            ZoneId zone
    ) {
        LocalDate workday = session.getWorkday();
        if (schedule != null && schedule.fixedEndTime() != null) {
            LocalDateTime shiftEnd = workday.atTime(schedule.fixedEndTime());
            if (schedule.fixedStartTime() != null
                    && !schedule.fixedEndTime().isAfter(schedule.fixedStartTime())) {
                shiftEnd = shiftEnd.plusDays(1); // overnight shift ends the next day
            }
            return shiftEnd.plusMinutes(cutoffMinutes);
        }
        LocalDateTime clockInLocal = session.getClockInAtUtc()
                .atZone(ZoneOffset.UTC)
                .withZoneSameInstant(zone)
                .toLocalDateTime();
        return clockInLocal.plusMinutes(cutoffMinutes);
    }
}
