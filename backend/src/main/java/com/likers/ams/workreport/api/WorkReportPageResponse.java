package com.likers.ams.workreport.api;

import org.springframework.data.domain.Page;

import java.util.List;

public record WorkReportPageResponse(
        List<WorkReportResponse> content,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
    public static WorkReportPageResponse from(Page<WorkReportResponse> page) {
        return new WorkReportPageResponse(
                page.getContent(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages()
        );
    }
}
