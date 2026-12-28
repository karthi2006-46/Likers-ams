package com.likers.ams.task.api;

import com.likers.ams.task.TaskExtensionStatus;

import java.time.LocalDateTime;

/** Immutable extension-request history entry for the admin completed listing. */
public record CompletedTaskExtensionResponse(
        Long id,
        TaskExtensionStatus status,
        String reason,
        String reviewerReason,
        LocalDateTime requestedAtUtc,
        LocalDateTime reviewedAtUtc
) {
}
