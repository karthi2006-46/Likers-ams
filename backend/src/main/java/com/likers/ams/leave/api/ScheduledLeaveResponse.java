package com.likers.ams.leave.api;

import com.likers.ams.leave.LeavePayTreatment;
import com.likers.ams.leave.ScheduledLeaveStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record ScheduledLeaveResponse(
        Long id,
        Long employeeId,
        String employeeName,
        Long leaveTypeId,
        String leaveTypeName,
        LeavePayTreatment payTreatment,
        LocalDate startsOn,
        LocalDate endsOn,
        String reason,
        ScheduledLeaveStatus status,
        String cancellationReason,
        LocalDateTime createdAtUtc,
        LocalDateTime updatedAtUtc
) {
}
