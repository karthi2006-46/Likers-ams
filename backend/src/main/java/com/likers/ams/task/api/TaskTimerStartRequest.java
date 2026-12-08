package com.likers.ams.task.api;

import jakarta.validation.constraints.NotNull;

public record TaskTimerStartRequest(@NotNull Long taskAssignmentId) {
}
