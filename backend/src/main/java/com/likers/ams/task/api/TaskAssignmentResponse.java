package com.likers.ams.task.api;

import com.likers.ams.task.TaskAssignmentStatus;
import com.likers.ams.task.TaskPriority;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record TaskAssignmentResponse(
        Long id,
        Long taskId,
        String taskTitleSnapshot,
        String description,
        String projectName,
        TaskPriority priority,
        LocalDate dueOn,
        Long employeeId,
        String employeeName,
        LocalDate scheduledFor,
        TaskAssignmentStatus status,
        Long assignedBy,
        LocalDateTime assignedAtUtc,
        LocalDateTime updatedAtUtc,
        LocalDate effectiveDueOn,
        boolean overdue,
        long totalWorkedSeconds,
        LocalDateTime completedAtUtc,
        Long completedBy,
        String adminNote,
        boolean waitingForAdmin
) {
}
