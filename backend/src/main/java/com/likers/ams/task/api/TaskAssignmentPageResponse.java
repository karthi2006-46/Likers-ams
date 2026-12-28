package com.likers.ams.task.api;

import java.util.List;

/** Assignment page with the tab badge counts for the same period and scope. */
public record TaskAssignmentPageResponse(
        List<TaskAssignmentResponse> content,
        int page,
        int size,
        long totalElements,
        int totalPages,
        TaskAssignmentTabCounts tabCounts
) {
}
