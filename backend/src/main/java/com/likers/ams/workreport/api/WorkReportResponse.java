package com.likers.ams.workreport.api;

import com.likers.ams.workreport.WorkReport;
import com.likers.ams.workreport.WorkReportItem;
import com.likers.ams.workreport.WorkReportStatus;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

public record WorkReportResponse(
        Long id,
        Long employeeId,
        String employeeName,
        LocalDate reportDate,
        String summary,
        String blockers,
        WorkReportStatus status,
        LocalDateTime submittedAtUtc,
        LocalDateTime updatedAtUtc,
        List<WorkReportItemResponse> items,
        boolean editable
) {
    public record WorkReportItemResponse(
            Long id,
            String taskDescription,
            String projectName,
            int minutesSpent
    ) {
        static WorkReportItemResponse from(WorkReportItem item) {
            return new WorkReportItemResponse(
                    item.getId(),
                    item.getTaskDescription(),
                    item.getProjectName(),
                    item.getMinutesSpent()
            );
        }
    }

    public static WorkReportResponse from(WorkReport report, boolean editable) {
        return new WorkReportResponse(
                report.getId(),
                report.getEmployee().getId(),
                report.getEmployee().getFirstName() + " " + report.getEmployee().getLastName(),
                report.getReportDate(),
                report.getSummary(),
                report.getBlockers(),
                report.getStatus(),
                report.getSubmittedAtUtc(),
                report.getUpdatedAtUtc(),
                report.getItems().stream().map(WorkReportItemResponse::from).toList(),
                editable
        );
    }

    public static WorkReportResponse empty(Long employeeId, LocalDate reportDate) {
        return new WorkReportResponse(
                null, employeeId, null, reportDate, null, null,
                WorkReportStatus.DRAFT, null, null, List.of(), true
        );
    }
}
