package com.likers.ams.attendance.api;

import com.likers.ams.attendance.CorrectionRequestStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CorrectionDecisionRequest(
        @NotNull CorrectionRequestStatus decision,
        @NotBlank @Size(max = 1000) String reason
) {
}
