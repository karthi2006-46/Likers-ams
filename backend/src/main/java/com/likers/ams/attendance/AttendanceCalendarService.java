package com.likers.ams.attendance;

import com.likers.ams.holiday.HolidayRepository;
import com.likers.ams.leave.ScheduledLeaveRepository;
import com.likers.ams.schedule.ScheduleManagementService;
import com.likers.ams.schedule.api.ScheduleResponse;
import org.springframework.stereotype.Service;

import java.time.LocalDate;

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

    public AttendanceCalendarService(
            ScheduleManagementService scheduleManagementService,
            ScheduledLeaveRepository scheduledLeaveRepository,
            HolidayRepository holidayRepository
    ) {
        this.scheduleManagementService = scheduleManagementService;
        this.scheduledLeaveRepository = scheduledLeaveRepository;
        this.holidayRepository = holidayRepository;
    }

    public ScheduleResponse scheduleFor(Long employeeId, LocalDate workday) {
        return scheduleManagementService.resolveForEmployeeWorkday(employeeId, workday)
                .filter(ScheduleResponse::active)
                .orElse(null);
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
