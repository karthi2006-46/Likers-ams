package com.likers.ams.attendance.api;

import org.springframework.data.domain.Page;

import java.util.List;

public record TeamAttendancePageResponse(
        List<TeamAttendanceItem> content,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
    public static TeamAttendancePageResponse from(Page<TeamAttendanceItem> page) {
        return new TeamAttendancePageResponse(
                page.getContent(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages()
        );
    }
}
