package com.likers.ams.task.api;

import jakarta.validation.constraints.NotNull;

import java.time.LocalDate;

public record TaskAssignmentRequest(
        @NotNull Long employeeId,
        @NotNull LocalDate scheduledFor
) {
}
