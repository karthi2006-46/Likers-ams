package com.likers.ams.holiday.api;

import jakarta.validation.constraints.NotNull;

public record HolidayActiveRequest(@NotNull Boolean active) {
}
