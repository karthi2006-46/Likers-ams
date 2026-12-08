package com.likers.ams.attendance.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record EmployeeExplanationRequest(
        @NotBlank @Size(max = 1000) String reason,
        @Size(max = 4000) String supportingNote
) {
}
