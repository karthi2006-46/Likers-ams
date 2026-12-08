package com.likers.ams.attendance.api;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record AttendanceReviewItem(
        Long attendanceSessionId,
        Long employeeId,
        String employeeName,
        String employeeCode,
        LocalDate workday,
        LocalDateTime clockInAtUtc,
        LocalDateTime clockOutAtUtc,
        String reviewReason,
        AttendanceExplanationResponse explanation
) {
}
