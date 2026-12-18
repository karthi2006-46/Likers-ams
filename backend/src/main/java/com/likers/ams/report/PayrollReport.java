package com.likers.ams.report;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Payroll attendance report data (no salary, rates or deductions). */
public record PayrollReport(
        LocalDate from,
        LocalDate to,
        LocalDateTime generatedAtUtc,
        String timezoneId,
        String generatedBy,
        List<Row> rows,
        List<EmployeeTotals> totals
) {
    public record Row(
            Long employeeId,
            String employeeCode,
            String employeeName,
            LocalDate date,
            PayrollDayStatus status,
            LocalDateTime signInAtUtc,
            LocalDateTime signOutAtUtc,
            long lateSeconds,
            long loginSeconds,
            long netWorkSeconds,
            long breakSeconds,
            long overtimeSeconds,
            long shortfallSeconds,
            com.likers.ams.attendance.AttendanceTone netWorkTone,
            com.likers.ams.attendance.AttendanceTone breakTone,
            String flags
    ) {
    }

    public record EmployeeTotals(
            Long employeeId,
            String employeeCode,
            String employeeName,
            int presentDays,
            int absentDays,
            int leaveDays,
            int lateDays,
            long netWorkSeconds,
            long breakSeconds,
            long overtimeSeconds,
            long shortfallSeconds
    ) {
    }
}
