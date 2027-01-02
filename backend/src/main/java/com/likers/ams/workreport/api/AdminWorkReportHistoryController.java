package com.likers.ams.workreport.api;

import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.report.AttendanceReportPeriod;
import com.likers.ams.workreport.AdminWorkReportHistoryService;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/** Read-only, admin-only view of stored work report history. No mutating endpoints. */
@RestController
@RequestMapping("/api/v1/admin/work-report-history")
@PreAuthorize("hasRole('ADMIN')")
public class AdminWorkReportHistoryController {
    private final AdminWorkReportHistoryService service;

    public AdminWorkReportHistoryController(AdminWorkReportHistoryService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public AdminWorkReportHistoryListResponse list(
            @RequestParam(defaultValue = "DAILY") AttendanceReportPeriod period,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) Long employeeId,
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size
    ) {
        return service.list(period, date, employeeId, page, size);
    }

    @GetMapping("/missing")
    @PreAuthorize("hasRole('ADMIN')")
    public AdminWorkReportHistoryMissingResponse missing(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date
    ) {
        return service.missing(date);
    }

    @GetMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public AdminWorkReportHistoryDetailResponse detail(
            @PathVariable Long id,
            @AuthenticationPrincipal AccountPrincipal actor
    ) {
        return service.detail(actor == null ? null : actor.getEmployeeId(), id);
    }
}
