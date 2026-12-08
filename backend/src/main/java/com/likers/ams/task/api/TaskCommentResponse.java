package com.likers.ams.task.api;

import java.time.LocalDateTime;

public record TaskCommentResponse(
        Long id,
        Long taskAssignmentId,
        Long employeeId,
        String employeeName,
        String commentText,
        LocalDateTime createdAtUtc
) {
}
