package com.likers.ams.leave.api;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.NotBlank;

import java.time.LocalDate;

public record ScheduledLeaveUpdateRequest(
        @NotNull Long leaveTypeId,
        @NotNull LocalDate startsOn,
        @NotNull LocalDate endsOn,
        @NotBlank @Size(max = 1000) String reason
) {
}
