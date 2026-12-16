package com.likers.ams.attendance.api;

import org.springframework.data.domain.Page;

import java.util.List;

public record CorrectionRequestPageResponse(
        List<CorrectionRequestResponse> content,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
    public static CorrectionRequestPageResponse from(Page<CorrectionRequestResponse> page) {
        return new CorrectionRequestPageResponse(
                page.getContent(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages()
        );
    }
}
