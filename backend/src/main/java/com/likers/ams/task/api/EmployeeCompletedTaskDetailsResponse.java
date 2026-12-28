package com.likers.ams.task.api;

import java.time.LocalDateTime;
import java.util.List;

/** Completed assignment row plus comments and timer segments for the owning employee. */
public record EmployeeCompletedTaskDetailsResponse(
        EmployeeCompletedTaskResponse task,
        List<EmployeeTaskCommentResponse> comments,
        List<EmployeeTaskTimerSegmentResponse> timerSegments
) {
    public record EmployeeTaskCommentResponse(
            String commentText,
            LocalDateTime createdAtUtc
    ) {
    }

    public record EmployeeTaskTimerSegmentResponse(
            LocalDateTime startedAtUtc,
            LocalDateTime endedAtUtc,
            long durationSeconds
    ) {
    }
}
