package com.likers.ams.schedule.api;

import jakarta.validation.constraints.NotNull;

public record ScheduleActiveRequest(@NotNull Boolean active) {
}
