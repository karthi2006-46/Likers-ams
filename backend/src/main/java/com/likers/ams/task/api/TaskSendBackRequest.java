package com.likers.ams.task.api;

import jakarta.validation.constraints.Size;

/** Optional Admin note when a submitted task is sent back to the employee. */
public record TaskSendBackRequest(@Size(max = 1000) String adminNote) {
}
