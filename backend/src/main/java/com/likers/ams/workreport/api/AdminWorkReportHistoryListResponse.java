package com.likers.ams.workreport.api;

import java.time.LocalDate;
import java.util.List;

/** Read-only paged admin view of stored work report copies and their period summary. */
public record AdminWorkReportHistoryListResponse(
        List<Entry> content,
        Summary summary,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
    public record Entry(
            Long id,
            String employeeName,
            String employeeCode,
            String department,
            LocalDate reportDate,
            int itemCount,
            int completedCount,
            int inProgressCount,
            int notStartedCount,
            int blockedCount,
            boolean tomorrowPlanPresent,
            String sentAtCompanyTime
    ) {
    }

    public record Summary(
            long totalReports,
            long distinctEmployees,
            long completed,
            long inProgress,
            long notStarted,
            long blocked
    ) {
    }
}
