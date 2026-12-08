package com.likers.ams.schedule.api;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

public record ScheduleAssignmentRequest(
        @NotNull Long employeeId,
        @NotNull LocalDate effectiveFrom,
        LocalDate effectiveTo
) {
}
