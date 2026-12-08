package com.likers.ams.schedule.api;

import java.util.List;

public record SchedulePageResponse(
        List<ScheduleResponse> content,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
}
