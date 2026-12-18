package com.likers.ams.attendance.api;

import com.likers.ams.attendance.AttendanceCorrectionRequest;
import com.likers.ams.attendance.CorrectionRequestStatus;
import com.likers.ams.attendance.CorrectionRequestType;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record CorrectionRequestResponse(
        Long id,
        Long employeeId,
        Long attendanceSessionId,
        LocalDate workday,
        CorrectionRequestType type,
        CorrectionRequestStatus status,
        String reason,
        LocalDateTime requestedClockInAtUtc,
        LocalDateTime requestedClockOutAtUtc,
        LocalDate requestedWorkday,
        Long breakId,
        LocalDateTime requestedBreakStartedAtUtc,
        LocalDateTime requestedBreakEndedAtUtc,
        LocalDateTime requestedAtUtc,
        Long reviewedBy,
        LocalDateTime reviewedAtUtc,
        String reviewerReason
) {
    public static CorrectionRequestResponse from(AttendanceCorrectionRequest request) {
        return new CorrectionRequestResponse(
                request.getId(),
                request.getEmployee().getId(),
                request.getAttendanceSession().getId(),
                request.getAttendanceSession().getWorkday(),
                request.getCorrectionType(),
                request.getStatus(),
                request.getReason(),
                request.getRequestedClockInAtUtc(),
                request.getRequestedClockOutAtUtc(),
                request.getRequestedWorkday(),
                request.getBreakId(),
                request.getRequestedBreakStartedAtUtc(),
                request.getRequestedBreakEndedAtUtc(),
                request.getRequestedAtUtc(),
                request.getReviewedBy() == null ? null : request.getReviewedBy().getId(),
                request.getReviewedAtUtc(),
                request.getReviewerReason()
        );
    }
}
