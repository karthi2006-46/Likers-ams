package com.likers.ams.task.api;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record TaskExtensionSubmission(
        @Min(1) int requestedDays,
        @NotBlank @Size(max = 1000) String reason
) {
}
