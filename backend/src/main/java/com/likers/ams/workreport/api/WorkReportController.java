package com.likers.ams.workreport.api;

import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.workreport.WorkReportService;
import jakarta.validation.Valid;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

/** Daily work report API (Policy section 8). Identity always comes from the principal. */
@RestController
@RequestMapping("/api/v1")
public class WorkReportController {
    private static final int MAX_PAGE_SIZE = 100;
    private final WorkReportService workReportService;

    public WorkReportController(WorkReportService workReportService) {
        this.workReportService = workReportService;
    }

    @GetMapping("/work-reports/today")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public WorkReportResponse today(@AuthenticationPrincipal AccountPrincipal employee) {
        return workReportService.today(employee.getEmployeeId());
    }

    @PutMapping("/work-reports/today")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public WorkReportResponse saveToday(
            @AuthenticationPrincipal AccountPrincipal employee,
            @Valid @RequestBody WorkReportSaveRequest request
    ) {
        return workReportService.saveToday(employee.getEmployeeId(), request);
    }

    @PostMapping("/work-reports/today/submit")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public WorkReportResponse submitToday(@AuthenticationPrincipal AccountPrincipal employee) {
        return workReportService.submitToday(employee.getEmployeeId());
    }

    @GetMapping("/work-reports")
    @PreAuthorize("hasRole('EMPLOYEE')")
    public WorkReportPageResponse history(
            @AuthenticationPrincipal AccountPrincipal employee,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        return WorkReportPageResponse.from(workReportService.history(
                employee.getEmployeeId(),
                from,
                to,
                PageRequest.of(pageable.getPageNumber(),
                        Math.min(pageable.getPageSize(), MAX_PAGE_SIZE),
                        Sort.by(Sort.Direction.DESC, "reportDate"))
        ));
    }

    @GetMapping("/admin/work-reports")
    @PreAuthorize("hasRole('ADMIN')")
    public WorkReportPageResponse adminList(            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) Long employeeId,
            @PageableDefault(size = 20) Pageable pageable
    ) {
        return WorkReportPageResponse.from(workReportService.adminList(
                date,
                employeeId,
                PageRequest.of(pageable.getPageNumber(),
                        Math.min(pageable.getPageSize(), MAX_PAGE_SIZE),
                        Sort.by(Sort.Direction.DESC, "reportDate"))
        ));
    }

    /** Audited admin edit of a locked or submitted report (employees cannot use it). */
    @PutMapping("/admin/work-reports/{reportId}")
    @PreAuthorize("hasRole('ADMIN')")
    public WorkReportResponse adminEdit(
            @PathVariable Long reportId,
            @Valid @RequestBody WorkReportAdminEditRequest request,
            @AuthenticationPrincipal AccountPrincipal actor
    ) {
        return workReportService.adminOverride(
                reportId, request.report(), actor.getEmployeeId(), request.reason());
    }
}
