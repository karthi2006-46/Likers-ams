package com.likers.ams.task.api;

import com.likers.ams.task.TaskPriority;
import com.likers.ams.task.TaskRecurrence;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record TaskResponse(
        Long id,
        String title,
        String description,
        String projectName,
        TaskPriority priority,
        TaskRecurrence recurrence,
        LocalDate startsOn,
        LocalDate dueOn,
        boolean archived,
        Long createdBy,
        LocalDateTime createdAtUtc,
        LocalDateTime updatedAtUtc
) {
}
