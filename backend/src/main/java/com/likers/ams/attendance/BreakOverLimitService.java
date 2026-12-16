package com.likers.ams.attendance;

import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.notification.NotificationService;
import com.likers.ams.schedule.api.ScheduleResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;

/**
 * Policy 4.4: when the day's break time first exceeds the schedule allowance,
 * send one notification per day to the employee and the admins. Idempotent via
 * the stable key BREAK_OVER_LIMIT:&lt;employeeId&gt;:&lt;workday&gt;. Also flags an
 * unfinished break left running past shift end (never ends it automatically).
 */
@Service
public class BreakOverLimitService {
    private final AttendanceBreakRepository attendanceBreakRepository;
    private final AttendanceSessionRepository attendanceSessionRepository;
    private final EmployeeAccountRepository employeeAccountRepository;
    private final AttendanceCalendarService calendarService;
    private final AttendanceCalculationService calculationService;
    private final NotificationService notificationService;
    private final Clock clock;
    private final String companyTimeZone;

    public BreakOverLimitService(
            AttendanceBreakRepository attendanceBreakRepository,
            AttendanceSessionRepository attendanceSessionRepository,
            EmployeeAccountRepository employeeAccountRepository,
            AttendanceCalendarService calendarService,
            AttendanceCalculationService calculationService,
            NotificationService notificationService,
            Clock clock,
            @Value("${ams.company-time-zone:}") String companyTimeZone
    ) {
        this.attendanceBreakRepository = attendanceBreakRepository;
        this.attendanceSessionRepository = attendanceSessionRepository;
        this.employeeAccountRepository = employeeAccountRepository;
        this.calendarService = calendarService;
        this.calculationService = calculationService;
        this.notificationService = notificationService;
        this.clock = clock;
        this.companyTimeZone = companyTimeZone;
    }

    @Scheduled(cron = "${ams.attendance.break-check.cron:0 * * * * *}")
    @Transactional
    public void checkBreaks() {
        Instant now = clock.instant();
        LocalDateTime nowUtc = LocalDateTime.ofInstant(now, ZoneOffset.UTC);
        ZoneId zone = ZoneId.of(companyTimeZone);
        LocalDateTime nowLocal = LocalDateTime.ofInstant(now, zone);

        for (AttendanceBreak runningBreak : attendanceBreakRepository.findByEndedAtUtcIsNull()) {
            AttendanceSession session = runningBreak.getAttendanceSession();
            Long employeeId = runningBreak.getEmployee().getId();
            LocalDate workday = session.getWorkday();
            ScheduleResponse schedule = calendarService.scheduleFor(employeeId, workday);
            List<AttendanceBreak> dayBreaks = attendanceBreakRepository
                    .findByAttendanceSession_Employee_IdAndAttendanceSession_WorkdayOrderByStartedAtUtcAsc(
                            employeeId, workday);

            AttendanceMetrics metrics = calculationService.calculate(
                    schedule,
                    AttendanceDayType.WORKING_DAY,
                    List.of(session),
                    dayBreaks,
                    zone,
                    now
            );

            if (metrics.breakSeconds() > metrics.breakAllowanceSeconds()) {
                String key = "BREAK_OVER_LIMIT:" + employeeId + ":" + workday;
                notificationService.notifyEmployee(
                        employeeId,
                        "ATTENDANCE",
                        "Break limit exceeded",
                        "Your break time today is over the allowed "
                                + (metrics.breakAllowanceSeconds() / 60) + " minutes. Extra break time is not counted as work.",
                        key
                );
                notifyAdmins(
                        "Break limit exceeded",
                        "Employee " + employeeId + " is over the break allowance for " + workday + ".",
                        key
                );
            }

            if (schedule != null && schedule.fixedEndTime() != null) {
                LocalDateTime shiftEnd = workday.atTime(schedule.fixedEndTime());
                if (schedule.fixedStartTime() != null
                        && !schedule.fixedEndTime().isAfter(schedule.fixedStartTime())) {
                    shiftEnd = shiftEnd.plusDays(1);
                }
                if (nowLocal.isAfter(shiftEnd)) {
                    if (!"Unfinished break".equals(session.getReviewReason())) {
                        session.setNeedsReview(true);
                        session.setReviewReason("Unfinished break");
                        session.setUpdatedAtUtc(nowUtc);
                        attendanceSessionRepository.saveAndFlush(session);
                    }
                    notificationService.notifyEmployee(
                            employeeId,
                            "ATTENDANCE",
                            "Unfinished break",
                            "Your break is still running after your shift ended. End it or submit a correction request.",
                            "UNFINISHED_BREAK:" + employeeId + ":" + workday
                    );
                }
            }
        }
    }

    private void notifyAdmins(String title, String message, String key) {
        for (EmployeeAccount admin : employeeAccountRepository
                .findByRoleAndActiveTrue(EmployeeRole.ADMIN, PageRequest.of(0, 100))
                .getContent()) {
            notificationService.notifyEmployee(admin.getId(), "ATTENDANCE", title, message, key);
        }
    }
}
