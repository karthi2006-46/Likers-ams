package com.likers.ams.holiday.api;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record HolidayResponse(
        Long id,
        LocalDate holidayDate,
        String name,
        String holidayType,
        boolean appliesGlobally,
        boolean active,
        List<HolidayEmployeeResponse> employees,
        LocalDateTime createdAtUtc,
        LocalDateTime updatedAtUtc
) {
}
