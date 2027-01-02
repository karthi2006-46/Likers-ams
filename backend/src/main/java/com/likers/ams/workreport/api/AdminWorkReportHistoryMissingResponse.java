package com.likers.ams.workreport.api;

import java.time.LocalDate;
import java.util.List;

/** Active employees expected to work on the selected day with no stored report. */
public record AdminWorkReportHistoryMissingResponse(
        LocalDate date,
        List<Entry> content
) {
    public record Entry(
            Long employeeId,
            String employeeCode,
            String employeeName,
            String department
    ) {
    }
}
