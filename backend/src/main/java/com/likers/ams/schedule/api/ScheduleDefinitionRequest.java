package com.likers.ams.schedule.api;

import com.likers.ams.schedule.ScheduleType;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import jakarta.validation.constraints.NotBlank;

import java.time.LocalTime;
import java.util.Set;

public record ScheduleDefinitionRequest(
        @NotBlank @Size(max = 120) String name,
        @NotNull ScheduleType scheduleType,
        LocalTime fixedStartTime,
        LocalTime fixedEndTime,
        @Min(1) Integer requiredMinutes,
        LocalTime allowedStartTime,
        LocalTime allowedEndTime,
        @Min(0) Integer gracePeriodMinutes,
        @Min(0) Integer breakAllowanceMinutes,
        @NotEmpty Set<@NotNull @Min(1) @Max(7) Integer> workingDays
) {
}
