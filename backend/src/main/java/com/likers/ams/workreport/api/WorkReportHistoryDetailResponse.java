package com.likers.ams.workreport.api;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/** Read-only details of one stored copy of a sent work report. */
public record WorkReportHistoryDetailResponse(
        Long id,
        LocalDate reportDate,
        LocalDateTime sentAtUtc,
        String summary,
        List<Item> items,
        String tomorrowPlan,
        Attendance attendance
) {
    public record Item(
            String title,
            String project,
            String priority,
            int minutes,
            String note,
            String status,
            String systemStatus
    ) {
    }

    public record Attendance(
            boolean recorded,
            String scheduleLabel,
            String firstSignIn,
            String lastSignOut,
            List<String> sessions,
            String loginTime,
            String breakTime,
            String netWorkTime,
            String lateBy,
            String overtime
    ) {
    }
}
