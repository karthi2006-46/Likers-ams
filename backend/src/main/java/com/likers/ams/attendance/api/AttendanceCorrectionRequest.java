package com.likers.ams.attendance.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

public record AttendanceCorrectionRequest(
        @NotNull LocalDateTime clockInAtUtc,
        @NotNull LocalDateTime clockOutAtUtc,
        @NotBlank @Size(max = 1000) String reason
) {
}
