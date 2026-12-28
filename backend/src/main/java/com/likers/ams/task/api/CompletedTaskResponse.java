package com.likers.ams.task.api;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Read-only completed assignment row, including legacy archived tasks. */
public record CompletedTaskResponse(
        Long assignmentId,
        Long taskId,
        String taskTitleSnapshot,
        boolean archived,
        Long assignedEmployeeId,
        String assignedEmployeeName,
        String assignedEmployeeCode,
        LocalDate dueOn,
        LocalDate effectiveDueOn,
        LocalDateTime completedAtUtc,
        Long completedBy,
        String completedByName,
        long totalWorkedSeconds,
        String adminNote,
        List<CompletedTaskExtensionResponse> extensionRequests
) {
}
