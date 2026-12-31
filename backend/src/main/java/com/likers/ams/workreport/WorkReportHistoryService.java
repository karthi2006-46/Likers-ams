package com.likers.ams.workreport;

import com.likers.ams.report.AttendanceReportPeriod;
import com.likers.ams.report.CompanyPeriodResolver;
import com.likers.ams.workreport.api.WorkReportHistoryDetailResponse;
import com.likers.ams.workreport.api.WorkReportHistoryListResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Read-only history of the authenticated employee's own sent work reports. */
@Service
public class WorkReportHistoryService {
    private static final int MAX_PAGE_SIZE = 100;

    private final WorkReportHistoryRepository repository;
    private final CompanyPeriodResolver periodResolver;

    public WorkReportHistoryService(
            WorkReportHistoryRepository repository,
            CompanyPeriodResolver periodResolver
    ) {
        this.repository = repository;
        this.periodResolver = periodResolver;
    }

    public WorkReportHistoryListResponse list(
            Long employeeId, AttendanceReportPeriod period, LocalDate date, int page, int size
    ) {
        CompanyPeriodResolver.ReportPeriodRange range = periodResolver.resolve(period, date);
        Page<WorkReportHistory> stored = repository
                .findByEmployeeIdAndReportDateBetweenOrderBySentAtUtcDescIdDesc(
                        employeeId, range.from(), range.to(),
                        PageRequest.of(Math.max(0, page), Math.min(Math.max(1, size), MAX_PAGE_SIZE)));
        List<WorkReportHistoryListResponse.Entry> entries = stored.getContent().stream()
                .map(report -> new WorkReportHistoryListResponse.Entry(
                        report.getId(),
                        report.getReportDate(),
                        report.getItemsJson() == null ? 0 : report.getItemsJson().size(),
                        completedCount(report.getItemsJson()),
                        report.getSentAtUtc()))
                .toList();
        return new WorkReportHistoryListResponse(
                entries, stored.getNumber(), stored.getSize(),
                stored.getTotalElements(), stored.getTotalPages());
    }

    public WorkReportHistoryDetailResponse detail(Long employeeId, Long reportId) {
        WorkReportHistory report = repository.findByIdAndEmployeeId(reportId, employeeId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Work report not found."));
        List<WorkReportHistoryDetailResponse.Item> items = new ArrayList<>();
        if (report.getItemsJson() != null) {
            for (Map<String, Object> row : report.getItemsJson()) {
                items.add(new WorkReportHistoryDetailResponse.Item(
                        text(row.get("title")),
                        text(row.get("project")),
                        text(row.get("priority")),
                        intValue(row.get("minutes")),
                        text(row.get("note")),
                        text(row.get("status")),
                        text(row.get("systemStatus"))
                ));
            }
        }
        Map<String, Object> att = report.getAttendanceJson();
        WorkReportHistoryDetailResponse.Attendance attendance =
                new WorkReportHistoryDetailResponse.Attendance(
                        att != null && Boolean.TRUE.equals(att.get("recorded")),
                        att == null ? null : text(att.get("scheduleLabel")),
                        att == null ? null : text(att.get("firstSignIn")),
                        att == null ? null : text(att.get("lastSignOut")),
                        att == null || att.get("sessions") == null
                                ? List.of() : stringList(att.get("sessions")),
                        att == null ? null : text(att.get("loginTime")),
                        att == null ? null : text(att.get("breakTime")),
                        att == null ? null : text(att.get("netWorkTime")),
                        att == null ? null : text(att.get("lateBy")),
                        att == null ? null : text(att.get("overtime"))
                );
        return new WorkReportHistoryDetailResponse(
                report.getId(),
                report.getReportDate(),
                report.getSentAtUtc(),
                report.getSummary(),
                items,
                report.getTomorrowPlan(),
                attendance
        );
    }

    private int completedCount(List<Map<String, Object>> items) {
        if (items == null) {
            return 0;
        }
        return (int) items.stream()
                .filter(row -> "COMPLETED".equals(text(row.get("status"))))
                .count();
    }

    private String text(Object value) {
        return value == null ? null : String.valueOf(value);
    }

    private int intValue(Object value) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        try {
            return value == null ? 0 : Integer.parseInt(String.valueOf(value));
        } catch (NumberFormatException exception) {
            return 0;
        }
    }

    @SuppressWarnings("unchecked")
    private List<String> stringList(Object value) {
        if (value instanceof List<?> list) {
            return list.stream().map(this::text).toList();
        }
        return List.of();
    }
}
