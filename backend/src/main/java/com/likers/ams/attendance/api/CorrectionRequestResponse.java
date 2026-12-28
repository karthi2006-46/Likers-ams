package com.likers.ams.attendance.api;

import com.likers.ams.attendance.AttendanceBreak;
import com.likers.ams.attendance.AttendanceCorrectionRequest;
import com.likers.ams.attendance.CorrectionRequestStatus;
import com.likers.ams.attendance.CorrectionRequestType;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record CorrectionRequestResponse(
        Long id,
        Long employeeId,
        String employeeName,
        String employeeCode,
        String department,
        Long attendanceSessionId,
        LocalDate workday,
        CorrectionRequestType type,
        CorrectionRequestStatus status,
        String reason,
        LocalDate originalWorkday,
        LocalDateTime originalClockInAtUtc,
        LocalDateTime originalClockOutAtUtc,
        LocalDateTime originalBreakStartedAtUtc,
        LocalDateTime originalBreakEndedAtUtc,
        LocalDateTime requestedClockInAtUtc,
        LocalDateTime requestedClockOutAtUtc,
        LocalDate requestedWorkday,
        Long breakId,
        LocalDateTime requestedBreakStartedAtUtc,
        LocalDateTime requestedBreakEndedAtUtc,
        LocalDateTime requestedAtUtc,
        Long reviewedBy,
        String reviewedByName,
        LocalDateTime reviewedAtUtc,
        String reviewerReason
) {
    public static CorrectionRequestResponse from(AttendanceCorrectionRequest request) {
        return from(request, null);
    }

    public static CorrectionRequestResponse from(
            AttendanceCorrectionRequest request,
            AttendanceBreak originalBreak
    ) {
        var employee = request.getEmployee();
        var session = request.getAttendanceSession();
        var reviewer = request.getReviewedBy();
        return new CorrectionRequestResponse(
                request.getId(),
                employee.getId(),
                employee.getFirstName() + " " + employee.getLastName(),
                employee.getEmployeeCode(),
                employee.getDepartment(),
                session.getId(),
                session.getWorkday(),
                request.getCorrectionType(),
                request.getStatus(),
                request.getReason(),
                session.getWorkday(),
                session.getClockInAtUtc(),
                session.getClockOutAtUtc(),
                originalBreak == null ? null : originalBreak.getStartedAtUtc(),
                originalBreak == null ? null : originalBreak.getEndedAtUtc(),
                request.getRequestedClockInAtUtc(),
                request.getRequestedClockOutAtUtc(),
                request.getRequestedWorkday(),
                request.getBreakId(),
                request.getRequestedBreakStartedAtUtc(),
                request.getRequestedBreakEndedAtUtc(),
                request.getRequestedAtUtc(),
                reviewer == null ? null : reviewer.getId(),
                reviewer == null ? null : reviewer.getFirstName() + " " + reviewer.getLastName(),
                request.getReviewedAtUtc(),
                request.getReviewerReason()
        );
    }
}
