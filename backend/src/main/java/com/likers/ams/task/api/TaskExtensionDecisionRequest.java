package com.likers.ams.task.api;

import com.likers.ams.task.TaskExtensionStatus;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record TaskExtensionDecisionRequest(
        @NotNull TaskExtensionStatus decision,
        /** Optional; defaults to the requested days. */
        Integer approvedDays,
        @NotBlank @Size(max = 1000) String reason
) {
}
