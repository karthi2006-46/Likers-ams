package com.likers.ams.attendance;

import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.schedule.api.ScheduleResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

/**
 * Policy 4.7: at the end of a working day with no sign-in, no leave and no
 * holiday, record ABSENT once. Idempotent: an existing day result or attendance
 * session prevents a second row, and the employee row is locked before the
 * final check. Overnight shifts are evaluated after the shift end on the next
 * day. Weekly offs, holidays and leave are never marked absent.
 */
@Service
public class AttendanceEndOfDayService {
    private static final String POLICY_VERSION = "1.1";

    private final EmployeeAccountRepository employeeAccountRepository;
    private final AttendanceSessionRepository attendanceSessionRepository;
    private final AttendanceDayResultRepository attendanceDayResultRepository;
    private final AttendanceCalendarService calendarService;
    private final Clock clock;
    private final String companyTimeZone;

    public AttendanceEndOfDayService(
            EmployeeAccountRepository employeeAccountRepository,
            AttendanceSessionRepository attendanceSessionRepository,
            AttendanceDayResultRepository attendanceDayResultRepository,
            AttendanceCalendarService calendarService,
            Clock clock,
            @Value("${ams.company-time-zone:}") String companyTimeZone
    ) {
        this.employeeAccountRepository = employeeAccountRepository;
        this.attendanceSessionRepository = attendanceSessionRepository;
        this.attendanceDayResultRepository = attendanceDayResultRepository;
        this.calendarService = calendarService;
        this.clock = clock;
        this.companyTimeZone = companyTimeZone;
    }

    @Scheduled(cron = "${ams.attendance.end-of-day.cron:0 */10 * * * *}")
    @Transactional
    public void markAbsences() {
        ZoneId zone = ZoneId.of(companyTimeZone);
        LocalDate today = LocalDate.ofInstant(clock.instant(), zone);
        // Yesterday covers overnight shifts and a missed run; today covers normal shifts.
        for (LocalDate workday : List.of(today.minusDays(1), today)) {
            evaluateWorkday(workday, zone);
        }
    }

    private void evaluateWorkday(LocalDate workday, ZoneId zone) {
        LocalDateTime nowLocal = LocalDateTime.ofInstant(clock.instant(), zone);
        LocalDateTime nowUtc = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        int page = 0;
        Page<EmployeeAccount> employees;
        do {
            employees = employeeAccountRepository.findByRoleAndActiveTrue(
                    EmployeeRole.EMPLOYEE, PageRequest.of(page++, 200));
            for (EmployeeAccount employee : employees) {
                ScheduleResponse schedule = calendarService.scheduleFor(employee.getId(), workday);
                if (schedule == null
                        || !schedule.workingDays().contains(workday.getDayOfWeek().getValue())) {
                    continue;
                }
                if (calendarService.dayType(employee.getId(), workday, schedule) != AttendanceDayType.WORKING_DAY) {
                    continue;
                }
                if (!workdayEnded(workday, schedule, nowLocal)) {
                    continue;
                }
                if (attendanceSessionRepository.existsByEmployee_IdAndWorkday(employee.getId(), workday)) {
                    continue;
                }
                if (attendanceDayResultRepository.existsByEmployee_IdAndWorkday(employee.getId(), workday)) {
                    continue;
                }
                Optional<EmployeeAccount> locked = employeeAccountRepository.findByIdForUpdate(employee.getId());
                if (locked.isEmpty()) {
                    continue;
                }
                if (attendanceDayResultRepository.existsByEmployee_IdAndWorkday(employee.getId(), workday)) {
                    continue;
                }
                AttendanceDayResult result = new AttendanceDayResult();
                result.setEmployee(locked.get());
                result.setWorkday(workday);
                result.setAttendanceStatus(AttendanceDayStatus.ABSENT);
                result.setSystemGenerated(true);
                result.setPolicyVersion(POLICY_VERSION);
                result.setEvaluatedAtUtc(nowUtc);
                result.setUpdatedAtUtc(nowUtc);
                attendanceDayResultRepository.saveAndFlush(result);
            }
        } while (employees.hasNext());
    }

    private boolean workdayEnded(LocalDate workday, ScheduleResponse schedule, LocalDateTime nowLocal) {
        if (schedule.fixedEndTime() != null) {
            LocalDateTime shiftEnd = workday.atTime(schedule.fixedEndTime());
            if (schedule.fixedStartTime() != null
                    && !schedule.fixedEndTime().isAfter(schedule.fixedStartTime())) {
                shiftEnd = shiftEnd.plusDays(1); // overnight shift
            }
            return nowLocal.isAfter(shiftEnd);
        }
        return nowLocal.isAfter(workday.plusDays(1).atStartOfDay());
    }
}
