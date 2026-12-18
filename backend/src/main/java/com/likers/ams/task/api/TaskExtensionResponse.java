package com.likers.ams.task.api;

import com.likers.ams.task.TaskExtensionRequest;
import com.likers.ams.task.TaskExtensionStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record TaskExtensionResponse(
        Long id,
        Long taskAssignmentId,
        Long employeeId,
        int requestedDays,
        Integer approvedDays,
        String reason,
        TaskExtensionStatus status,
        String reviewerReason,
        LocalDateTime requestedAtUtc,
        LocalDateTime reviewedAtUtc,
        LocalDate effectiveDueOn
) {
    public static TaskExtensionResponse from(TaskExtensionRequest request, LocalDate effectiveDueOn) {
        return new TaskExtensionResponse(
                request.getId(),
                request.getTaskAssignment().getId(),
                request.getEmployee().getId(),
                request.getRequestedDays(),
                request.getApprovedDays(),
                request.getReason(),
                request.getStatus(),
                request.getReviewerReason(),
                request.getRequestedAtUtc(),
                request.getReviewedAtUtc(),
                effectiveDueOn
        );
    }
}
