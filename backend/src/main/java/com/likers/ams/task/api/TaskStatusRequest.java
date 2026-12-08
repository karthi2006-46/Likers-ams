package com.likers.ams.task.api;

import com.likers.ams.task.TaskAssignmentStatus;
import jakarta.validation.constraints.NotNull;

public record TaskStatusRequest(@NotNull TaskAssignmentStatus status) {
}
