package com.likers.ams.attendance;

import com.likers.ams.schedule.ScheduleType;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

/**
 * One employee's attendance day. Additive employee-facing fields (schedule
 * context, review flags and the persisted day result) are always resolved for
 * the signed-in principal's own data.
 */
public record AttendanceResponse(
        Long id,
        Long employeeId,
        LocalDate workday,
        LocalDateTime clockInAtUtc,
        LocalDateTime clockOutAtUtc,
        String timezoneId,
        AttendanceState state,
        long workedSeconds,
        long breakSeconds,
        List<AttendanceBreakResponse> breaks,
        AttendanceDayType dayType,
        AttendanceMetrics metrics,
        ScheduleType scheduleType,
        LocalTime shiftStartTime,
        LocalTime shiftEndTime,
        long shiftSeconds,
        boolean incomplete,
        boolean needsReview,
        AttendanceDayStatus dayResultStatus
) {
}
