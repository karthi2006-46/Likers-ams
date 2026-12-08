package com.likers.ams.report;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record AttendanceReportResponse(
        AttendanceReportPeriod period,
        LocalDate from,
        LocalDate to,
        LocalDateTime generatedAtUtc,
        long totalSessions,
        long completedSessions,
        long totalWorkedSeconds,
        long totalBreakSeconds,
        List<EmployeeAttendanceSummary> employees
) {
}
