package com.likers.ams.task.api;

import com.likers.ams.task.TaskTimerEndReason;

import java.time.LocalDateTime;

public record TaskTimerResponse(
        Long id,
        Long taskAssignmentId,
        Long attendanceSessionId,
        LocalDateTime startedAtUtc,
        LocalDateTime endedAtUtc,
        TaskTimerEndReason endReason,
        String endReasonLabel,
        long durationSeconds
) {
}
