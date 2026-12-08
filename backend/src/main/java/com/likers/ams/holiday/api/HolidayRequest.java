package com.likers.ams.holiday.api;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.util.List;

public record HolidayRequest(
        @NotNull LocalDate holidayDate,
        @NotBlank @Size(max = 160) String name,
        @NotBlank @Size(max = 40) String holidayType,
        boolean appliesGlobally,
        @Size(max = 200) List<@NotNull @Positive Long> employeeIds
) {
}
