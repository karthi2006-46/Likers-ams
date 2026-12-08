package com.likers.ams.attendance.api;

import java.util.List;

public record AttendanceReviewPageResponse(
        List<AttendanceReviewItem> content,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
}
