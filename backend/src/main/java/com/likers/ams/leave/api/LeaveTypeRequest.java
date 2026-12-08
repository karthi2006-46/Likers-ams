package com.likers.ams.leave.api;

import com.likers.ams.leave.LeavePayTreatment;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record LeaveTypeRequest(
        @NotBlank @Size(max = 100) String name,
        @NotNull LeavePayTreatment payTreatment
) {
}
