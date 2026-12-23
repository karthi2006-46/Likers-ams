package com.likers.ams.attendance;

import com.likers.ams.holiday.HolidayRepository;
import com.likers.ams.leave.ScheduledLeaveRepository;
import com.likers.ams.schedule.ScheduleManagementService;
import com.likers.ams.schedule.api.ScheduleResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;

/**
 * Resolves the effective schedule and the calendar classification (leave,
 * holiday, weekly off, working day) for one employee and workday. Shared by the
 * attendance service and the scheduled jobs so the rules live in one place.
 */
@Service
public class AttendanceCalendarService {
    private final ScheduleManagementService scheduleManagementService;
    private final ScheduledLeaveRepository scheduledLeaveRepository;
    private final HolidayRepository holidayRepository;
    private final Clock clock;
    private final String companyTimeZone;

    public AttendanceCalendarService(
            ScheduleManagementService scheduleManagementService,
            ScheduledLeaveRepository scheduledLeaveRepository,
            HolidayRepository holidayRepository,
            Clock clock,
            @Value("${ams.company-time-zone:}") String companyTimeZone
    ) {
        this.scheduleManagementService = scheduleManagementService;
        this.scheduledLeaveRepository = scheduledLeaveRepository;
        this.holidayRepository = holidayRepository;
        this.clock = clock;
        this.companyTimeZone = companyTimeZone;
    }

    /**
     * A past workday keeps the schedule that was effective then, even if it has
     * since been soft-deleted. Today and future days require an active schedule.
     */
    public ScheduleResponse scheduleFor(Long employeeId, LocalDate workday) {
        ScheduleResponse schedule = scheduleManagementService
                .resolveForEmployeeWorkday(employeeId, workday)
                .orElse(null);
        if (schedule == null) {
            return null;
        }
        if (isPastWorkday(workday)) {
            return schedule;
        }
        return schedule.active() ? schedule : null;
    }

    private boolean isPastWorkday(LocalDate workday) {
        if (companyTimeZone == null || companyTimeZone.isBlank()) {
            return false;
        }
        LocalDate today = LocalDate.ofInstant(clock.instant(), ZoneId.of(companyTimeZone));
        return workday.isBefore(today);
    }

    public AttendanceDayType dayType(Long employeeId, LocalDate workday, ScheduleResponse schedule) {
        if (scheduledLeaveRepository.existsScheduledOverlap(employeeId, workday, workday, null)) {
            return AttendanceDayType.LEAVE;
        }
        if (holidayRepository.existsApplicableHoliday(employeeId, workday)) {
            return AttendanceDayType.HOLIDAY;
        }
        if (schedule != null && !schedule.workingDays().contains(workday.getDayOfWeek().getValue())) {
            return AttendanceDayType.WEEKLY_OFF;
        }
        return AttendanceDayType.WORKING_DAY;
    }

    public boolean isWorkingDay(Long employeeId, LocalDate workday) {
        ScheduleResponse schedule = scheduleFor(employeeId, workday);
        return schedule != null
                && schedule.workingDays().contains(workday.getDayOfWeek().getValue())
                && dayType(employeeId, workday, schedule) == AttendanceDayType.WORKING_DAY;
    }
}
