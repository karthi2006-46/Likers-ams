package com.likers.ams.attendance.api;

import com.likers.ams.attendance.CorrectionRequestType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Employee correction request (Policy 4.9). Which fields are required depends on
 * the type; the service validates that.
 */
public record CorrectionRequestSubmission(
        @NotNull CorrectionRequestType type,
        @NotBlank @Size(max = 1000) String reason,
        LocalDateTime requestedClockInAtUtc,
        LocalDateTime requestedClockOutAtUtc,
        LocalDate requestedWorkday,
        Long breakId,
        LocalDateTime requestedBreakStartedAtUtc,
        LocalDateTime requestedBreakEndedAtUtc
) {
}
