package com.likers.ams.report;

public record EmployeeAttendanceSummary(
        Long employeeId,
        String employeeCode,
        String employeeName,
        long sessionCount,
        long completedSessionCount,
        long workedSeconds,
        long breakSeconds
) {
}
