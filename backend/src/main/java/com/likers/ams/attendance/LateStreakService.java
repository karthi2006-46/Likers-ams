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
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;

/**
 * Policy 4.6: three consecutive working days with a late sign-in send one
 * notification to the employee and the admins. Leave, holiday and weekly-off
 * days neither count nor break the streak. Key: LATE_STREAK:&lt;employeeId&gt;:&lt;thirdDay&gt;,
 * so further late days extend the streak without repeating the notification.
 */
@Service
public class LateStreakService {
    private static final int REQUIRED_STREAK = 3;
    private static final int MAX_LOOKBACK_DAYS = 62;

    private final AttendanceSessionRepository attendanceSessionRepository;
    private final AttendanceCalendarService calendarService;
    private final EmployeeAccountRepository employeeAccountRepository;
    private final NotificationService notificationService;
    private final Clock clock;
    private final String companyTimeZone;

    public LateStreakService(
            AttendanceSessionRepository attendanceSessionRepository,
            AttendanceCalendarService calendarService,
            EmployeeAccountRepository employeeAccountRepository,
            NotificationService notificationService,
            Clock clock,
            @Value("${ams.company-time-zone:}") String companyTimeZone
    ) {
        this.attendanceSessionRepository = attendanceSessionRepository;
        this.calendarService = calendarService;
        this.employeeAccountRepository = employeeAccountRepository;
        this.notificationService = notificationService;
        this.clock = clock;
        this.companyTimeZone = companyTimeZone;
    }

    @Scheduled(cron = "${ams.attendance.late-streak.cron:0 */5 * * * *}")
    @Transactional
    public void checkLateStreaks() {
        ZoneId zone = ZoneId.of(companyTimeZone);
        LocalDate workday = LocalDate.ofInstant(clock.instant(), zone);
        for (AttendanceSession session : attendanceSessionRepository.findByWorkdayAndWasLateTrue(workday)) {
            Long employeeId = session.getEmployee().getId();
            LocalDate thirdDay = thirdDayOfStreak(employeeId, workday);
            if (thirdDay == null) {
                continue;
            }
            String key = "LATE_STREAK:" + employeeId + ":" + thirdDay;
            notificationService.notifyEmployee(
                    employeeId,
                    "ATTENDANCE",
                    "Three late days in a row",
                    "You have signed in late on three consecutive working days. Please review your schedule.",
                    key
            );
            for (EmployeeAccount admin : employeeAccountRepository
                    .findByRoleAndActiveTrue(EmployeeRole.ADMIN, PageRequest.of(0, 100))
                    .getContent()) {
                notificationService.notifyEmployee(
                        admin.getId(),
                        "ATTENDANCE",
                        "Employee late three days in a row",
                        "Employee " + employeeId + " has been late on three consecutive working days (" + thirdDay + ").",
                        key
                );
            }
        }
    }

    /**
     * Walks back from {@code workday}. Returns the third late working day of the
     * streak (counting from its start), or null when the streak is shorter than
     * three. Using the third day from the start keeps the dedupe key stable when
     * the streak grows. Leave/holiday/weekly-off days are skipped and do not reset
     * the streak; a day with no sign-in or an on-time sign-in ends it.
     */
    private LocalDate thirdDayOfStreak(Long employeeId, LocalDate workday) {
        List<LocalDate> lateDaysNewestFirst = new java.util.ArrayList<>();
        LocalDate cursor = workday;
        for (int i = 0; i < MAX_LOOKBACK_DAYS; i++) {
            ScheduleResponse schedule = calendarService.scheduleFor(employeeId, cursor);
            if (schedule == null) {
                break;
            }
            boolean scheduledDay = schedule.workingDays().contains(cursor.getDayOfWeek().getValue());
            AttendanceDayType dayType = calendarService.dayType(employeeId, cursor, schedule);
            if (!scheduledDay || dayType != AttendanceDayType.WORKING_DAY) {
                cursor = cursor.minusDays(1);
                continue;
            }
            List<AttendanceSession> sessions =
                    attendanceSessionRepository.findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(employeeId, cursor);
            if (sessions.isEmpty() || sessions.stream().noneMatch(AttendanceSession::isWasLate)) {
                break;
            }
            lateDaysNewestFirst.add(cursor);
            cursor = cursor.minusDays(1);
        }
        if (lateDaysNewestFirst.size() < REQUIRED_STREAK) {
            return null;
        }
        return lateDaysNewestFirst.get(lateDaysNewestFirst.size() - REQUIRED_STREAK);
    }
}
