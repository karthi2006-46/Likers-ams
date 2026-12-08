package com.likers.ams.leave.api;

import java.util.List;

public record LeavePageResponse(
        List<ScheduledLeaveResponse> content,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
}
