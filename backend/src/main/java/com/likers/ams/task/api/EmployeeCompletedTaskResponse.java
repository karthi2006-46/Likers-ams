package com.likers.ams.task.api;

import com.likers.ams.task.TaskPriority;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Read-only completed assignment row for the owning employee. Never contains
 * other employees' names or ids, admin ids, or admin-only fields; the completing
 * admin is represented by display name only.
 */
public record EmployeeCompletedTaskResponse(
        Long assignmentId,
        String taskTitle,
        String description,
        String projectName,
        TaskPriority priority,
        LocalDate dueOn,
        LocalDateTime completedAtUtc,
        String completedByName,
        String adminNote,
        long totalWorkedSeconds,
        boolean archived,
        List<EmployeeCompletedExtensionResponse> extensionRequests
) {
}
