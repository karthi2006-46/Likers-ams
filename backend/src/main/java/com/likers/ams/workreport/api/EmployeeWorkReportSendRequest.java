package com.likers.ams.workreport.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

/** Email-only daily work report request; identity always comes from the principal. */
public record EmployeeWorkReportSendRequest(
        LocalDate reportDate,
        @NotBlank @Size(max = 100) String clientToken,
        @Size(max = 2000) String summary,
        @Size(max = 2000) String tomorrowPlan,
        List<Item> items
) {
    public enum ItemStatus {
        COMPLETED,
        IN_PROGRESS,
        NOT_STARTED,
        BLOCKED
    }

    public record Item(
            @Size(max = 240) String title,
            @Size(max = 160) String project,
            @Size(max = 16) String priority,
            Integer minutes,
            @Size(max = 1000) String note,
            String status
    ) {
    }
}
