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
        LocalDate effectiveDueOn,
        String employeeName,
        String employeeCode,
        String department,
        String reviewedByName,
        String taskTitleSnapshot
) {
    public static TaskExtensionResponse from(TaskExtensionRequest request, LocalDate effectiveDueOn) {
        var employee = request.getEmployee();
        var reviewer = request.getReviewedBy();
        return new TaskExtensionResponse(
                request.getId(),
                request.getTaskAssignment().getId(),
                employee.getId(),
                request.getRequestedDays(),
                request.getApprovedDays(),
                request.getReason(),
                request.getStatus(),
                request.getReviewerReason(),
                request.getRequestedAtUtc(),
                request.getReviewedAtUtc(),
                effectiveDueOn,
                employee.getFirstName() + " " + employee.getLastName(),
                employee.getEmployeeCode(),
                employee.getDepartment(),
                reviewer == null ? null : reviewer.getFirstName() + " " + reviewer.getLastName(),
                request.getTaskAssignment().getTaskTitleSnapshot()
        );
    }
}
