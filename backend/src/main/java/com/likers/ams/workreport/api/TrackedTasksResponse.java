package com.likers.ams.workreport.api;

import java.time.LocalDate;
import java.util.List;

/** Company-local date and that day's tracked task minutes from task timers. */
public record TrackedTasksResponse(
        LocalDate today,
        LocalDate reportDate,
        List<TrackedTask> tasks
) {
    public record TrackedTask(
            String title,
            String project,
            String priority,
            String systemStatus,
            Long assignmentId,
            int minutes
    ) {
    }
}
