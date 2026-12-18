package com.likers.ams.report;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Performance metrics per employee for a period. Metrics only - no composite score. */
public record PerformanceReport(
        Long employeeId,
        String employeeName,
        LocalDate from,
        LocalDate to,
        LocalDateTime generatedAtUtc,
        String timezoneId,
        int presentDays,
        int absentDays,
        int leaveDays,
        int lateDays,
        double punctualityPercentage,
        long netWorkSeconds,
        long shiftSeconds,
        long breakSeconds,
        long overtimeSeconds,
        long shortfallSeconds,
        int tasksAssigned,
        int tasksCompleted,
        int tasksCompletedOnTime,
        int extensionsRequested,
        int extensionsApproved,
        int extensionsRejected,
        long taskTimeLoggedSeconds,
        int daysOverBreakLimit,
        long averageBreakSeconds,
        List<String> notes
) {
}
