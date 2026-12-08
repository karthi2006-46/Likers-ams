package com.likers.ams.task.api;

import org.springframework.data.domain.Page;

import java.util.List;

public record TaskPageResponse<T>(
        List<T> content,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
    public static <T> TaskPageResponse<T> from(Page<T> page) {
        return new TaskPageResponse<>(
                page.getContent(),
                page.getNumber(),
                page.getSize(),
                page.getTotalElements(),
                page.getTotalPages()
        );
    }
}
