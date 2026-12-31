package com.likers.ams.workreport.api;

import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.report.AttendanceReportPeriod;
import com.likers.ams.workreport.EmployeeWorkReportEmailService;
import com.likers.ams.workreport.WorkReportHistoryService;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/** Email-only employee daily work report and read-only personal history. Identity comes only from the principal. */
@RestController
@RequestMapping("/api/v1/employee/work-reports")
public class EmployeeWorkReportController {
    private final EmployeeWorkReportEmailService service;
    private final WorkReportHistoryService historyService;

    public EmployeeWorkReportController(
            EmployeeWorkReportEmailService service,
            WorkReportHistoryService historyService
    ) {
        this.service = service;
        this.historyService = historyService;
    }

    @GetMapping("/tracked-tasks")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public TrackedTasksResponse trackedTasks(
            @AuthenticationPrincipal AccountPrincipal employee,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate reportDate
    ) {
        return service.trackedTasks(employee.getEmployeeId(), reportDate);
    }

    @PostMapping("/send")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public WorkReportSendResponse send(
            @AuthenticationPrincipal AccountPrincipal employee,
            @Valid @RequestBody EmployeeWorkReportSendRequest request
    ) {
        return service.send(employee.getEmployeeId(), request);
    }

    @GetMapping("/history")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public WorkReportHistoryListResponse history(
            @AuthenticationPrincipal AccountPrincipal employee,
            @RequestParam(defaultValue = "DAILY") AttendanceReportPeriod period,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return historyService.list(employee.getEmployeeId(), period, date, page, size);
    }

    @GetMapping("/history/{reportId}")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public WorkReportHistoryDetailResponse historyDetail(
            @AuthenticationPrincipal AccountPrincipal employee,
            @PathVariable Long reportId
    ) {
        return historyService.detail(employee.getEmployeeId(), reportId);
    }
}
