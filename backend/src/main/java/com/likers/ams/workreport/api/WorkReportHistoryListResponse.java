package com.likers.ams.workreport.api;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Paginated list of the authenticated employee's own sent work reports. */
public record WorkReportHistoryListResponse(
        List<Entry> content,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
    public record Entry(
            Long id,
            LocalDate reportDate,
            int itemCount,
            int completedCount,
            LocalDateTime sentAtUtc
    ) {
    }
}
