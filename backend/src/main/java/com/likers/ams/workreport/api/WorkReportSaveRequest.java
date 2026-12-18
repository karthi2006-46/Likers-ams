package com.likers.ams.workreport.api;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.util.List;

public record WorkReportSaveRequest(
        @Size(max = 2000) String summary,
        @Size(max = 2000) String blockers,
        @Size(max = 50) List<@Valid WorkReportItemRequest> items
) {
    public record WorkReportItemRequest(
            @NotBlank @Size(max = 1000) String taskDescription,
            @Size(max = 160) String projectName,
            @Min(0) @Max(1440) int minutesSpent
    ) {
    }
}
