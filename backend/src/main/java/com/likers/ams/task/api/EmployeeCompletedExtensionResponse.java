package com.likers.ams.task.api;

import com.likers.ams.task.TaskExtensionStatus;

import java.time.LocalDateTime;

/** Extension-request history visible to the owning employee; no internal ids. */
public record EmployeeCompletedExtensionResponse(
        TaskExtensionStatus status,
        String reason,
        LocalDateTime requestedAtUtc,
        LocalDateTime reviewedAtUtc,
        String reviewerReason
) {
}
