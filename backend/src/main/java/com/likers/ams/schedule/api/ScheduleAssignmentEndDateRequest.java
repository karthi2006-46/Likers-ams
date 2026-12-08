package com.likers.ams.schedule.api;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

public record ScheduleAssignmentEndDateRequest(@NotNull LocalDate effectiveTo) {
}
