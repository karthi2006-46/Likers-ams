package com.likers.ams.attendance.api;

import com.likers.ams.attendance.AttendanceResponse;
import org.springframework.data.domain.Page;

import java.util.List;

public record AttendancePageResponse(
        List<AttendanceResponse> content,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
    public static AttendancePageResponse from(Page<AttendanceResponse> page) {
        return new AttendancePageResponse(
                page.getContent(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages()
        );
    }
}
