package com.likers.ams.schedule.api;

import com.likers.ams.schedule.ScheduleType;

import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

public record ScheduleResponse(
        Long id,
        String name,
        ScheduleType scheduleType,
        LocalTime fixedStartTime,
        LocalTime fixedEndTime,
        Integer requiredMinutes,
        LocalTime allowedStartTime,
        LocalTime allowedEndTime,
        Integer gracePeriodMinutes,
        Integer breakAllowanceMinutes,
        List<Integer> workingDays,
        boolean active,
        LocalDateTime createdAtUtc,
        LocalDateTime updatedAtUtc
) {
}
