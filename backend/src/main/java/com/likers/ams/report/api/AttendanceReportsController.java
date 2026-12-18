package com.likers.ams.report.api;

import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.report.AttendanceReportPeriod;
import com.likers.ams.report.AttendanceReportResponse;
import com.likers.ams.report.AttendanceReportService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;

@RestController
@RequestMapping("/api/v1")
public class AttendanceReportsController {
    private final AttendanceReportService attendanceReportService;

    public AttendanceReportsController(AttendanceReportService attendanceReportService) {
        this.attendanceReportService = attendanceReportService;
    }

    @GetMapping("/admin/reports/attendance")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public AttendanceReportResponse adminAttendanceReport(
            @RequestParam AttendanceReportPeriod period,
            @RequestParam LocalDate date,
            @RequestParam(required = false) Long employeeId
    ) {
        return attendanceReportService.attendanceReport(period, date, employeeId);
    }

    @GetMapping("/reports/attendance")
    @PreAuthorize("hasAuthority('ROLE_EMPLOYEE')")
    public AttendanceReportResponse employeeAttendanceReport(
            @RequestParam AttendanceReportPeriod period,
            @RequestParam LocalDate date,
            @AuthenticationPrincipal AccountPrincipal employee
    ) {
        return attendanceReportService.attendanceReport(period, date, employee.getEmployeeId());
    }
}
