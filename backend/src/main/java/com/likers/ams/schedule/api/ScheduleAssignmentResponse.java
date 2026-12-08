package com.likers.ams.schedule.api;

import java.time.LocalDate;

public record ScheduleAssignmentResponse(
        Long id,
        Long scheduleId,
        String scheduleName,
        Long employeeId,
        String employeeCode,
        String employeeName,
        LocalDate effectiveFrom,
        LocalDate effectiveTo
) {
}
