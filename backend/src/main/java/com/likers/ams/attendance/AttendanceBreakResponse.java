package com.likers.ams.attendance;

import java.time.LocalDateTime;

public record AttendanceBreakResponse(
        Long id,
        LocalDateTime startedAtUtc,
        LocalDateTime endedAtUtc,
        long durationSeconds
) {
}
