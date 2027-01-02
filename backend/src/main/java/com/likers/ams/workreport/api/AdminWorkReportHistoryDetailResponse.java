package com.likers.ams.workreport.api;

import java.time.LocalDate;
import java.util.List;

/** Read-only details of one stored work report copy for an admin. */
public record AdminWorkReportHistoryDetailResponse(
        Long id,
        EmployeeBlock employee,
        LocalDate reportDate,
        String sentAtCompanyTime,
        String summary,
        int itemCount,
        int completedCount,
        int inProgressCount,
        int notStartedCount,
        int blockedCount,
        List<WorkReportHistoryDetailResponse.Item> items,
        boolean tomorrowPlanPresent,
        String tomorrowPlan,
        WorkReportHistoryDetailResponse.Attendance attendance
) {
    /** Minimal employee identity fields only; never includes credentials or contact details. */
    public record EmployeeBlock(
            Long employeeId,
            String employeeCode,
            String firstName,
            String lastName,
            String department,
            String designation
    ) {
    }
}
