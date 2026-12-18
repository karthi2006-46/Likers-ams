package com.likers.ams.attendance;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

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
        List<AttendanceBreakResponse> breaks
) {
}
