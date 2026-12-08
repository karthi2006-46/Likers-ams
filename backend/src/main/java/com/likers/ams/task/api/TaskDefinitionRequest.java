package com.likers.ams.task.api;

import com.likers.ams.task.TaskPriority;
import com.likers.ams.task.TaskRecurrence;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record TaskDefinitionRequest(
        @NotBlank @Size(max = 240) String title,
        @Size(max = 65000) String description,
        @Size(max = 160) String projectName,
        @NotNull TaskPriority priority,
        @NotNull TaskRecurrence recurrence,
        LocalDate startsOn,
        LocalDate dueOn
) {
}
