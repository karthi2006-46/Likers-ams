package com.likers.ams.holiday.api;

import java.util.List;

public record HolidayPageResponse(
        List<HolidayResponse> content,
        int page,
        int size,
        long totalElements,
        int totalPages
) {
}
