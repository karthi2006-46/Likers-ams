package com.likers.ams.workreport.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** Admin-only edit of a locked/submitted work report; the reason is mandatory. */
public record WorkReportAdminEditRequest(
        @NotNull @Valid WorkReportSaveRequest report,
        @NotBlank @Size(max = 1000) String reason
) {
}
