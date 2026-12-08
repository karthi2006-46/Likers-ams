package com.likers.ams.attendance.api;

import com.likers.ams.attendance.AttendanceExplanationDecision;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record AttendanceExplanationResponse(
        Long id,
        Long attendanceSessionId,
        LocalDate workday,
        String reason,
        String supportingNote,
        AttendanceExplanationDecision decision,
        String reviewerReason,
        LocalDateTime createdAtUtc,
        LocalDateTime reviewedAtUtc
) {
}
