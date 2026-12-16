package com.likers.ams.report.api;

import com.likers.ams.audit.AuditLogService;
import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.report.AttendanceReportPeriod;
import com.likers.ams.report.AttendanceReportResponse;
import com.likers.ams.report.AttendanceReportService;
import com.likers.ams.report.PayrollReport;
import com.likers.ams.report.PayrollReportExcelExporter;
import com.likers.ams.report.PayrollReportRequest;
import com.likers.ams.report.PerformanceReport;
import com.likers.ams.report.ReportPdfExporter;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1")
public class AttendanceReportsController {
    /** Download formats. An unknown value is a 400 (type mismatch), never free text. */
    public enum ReportFormat {
        XLSX,
        PDF
    }

    private static final MediaType XLSX =
            MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet");

    private final AttendanceReportService attendanceReportService;
    private final PayrollReportExcelExporter payrollReportExcelExporter;
    private final ReportPdfExporter reportPdfExporter;
    private final AuditLogService auditLogService;

    public AttendanceReportsController(
            AttendanceReportService attendanceReportService,
            PayrollReportExcelExporter payrollReportExcelExporter,
            ReportPdfExporter reportPdfExporter,
            AuditLogService auditLogService
    ) {
        this.attendanceReportService = attendanceReportService;
        this.payrollReportExcelExporter = payrollReportExcelExporter;
        this.reportPdfExporter = reportPdfExporter;
        this.auditLogService = auditLogService;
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

    /**
     * Employee self report. Deliberately EMPLOYEE-only: an Admin with a schedule
     * uses the admin reports, not this endpoint.
     */
    @GetMapping("/reports/attendance")
    @PreAuthorize("hasAuthority('ROLE_EMPLOYEE')")
    public AttendanceReportResponse employeeAttendanceReport(
            @RequestParam AttendanceReportPeriod period,
            @RequestParam LocalDate date,
            @AuthenticationPrincipal AccountPrincipal employee
    ) {
        return attendanceReportService.attendanceReport(period, date, employee.getEmployeeId());
    }

    @GetMapping("/admin/reports/payroll")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<byte[]> payrollReport(
            @RequestParam(required = false) List<Long> employeeIds,
            @RequestParam(required = false) AttendanceReportPeriod period,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate date,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "XLSX") ReportFormat format,
            @AuthenticationPrincipal AccountPrincipal actor
    ) {
        PayrollReport report = attendanceReportService.payrollReport(
                new PayrollReportRequest(employeeIds, period, date, from, to),
                actor.getUsername()
        );
        boolean pdf = format == ReportFormat.PDF;
        byte[] content = pdf
                ? reportPdfExporter.payrollPdf(report)
                : payrollReportExcelExporter.toExcel(report);
        // Audit only after the file was generated successfully.
        auditLogService.record(
                actor.getEmployeeId(),
                "ATTENDANCE_REPORT_DOWNLOADED",
                "ATTENDANCE_REPORT",
                "PAYROLL",
                null,
                Map.of(
                        "format", format.name(),
                        "from", report.from().toString(),
                        "to", report.to().toString(),
                        "employeeIds", employeeIds == null ? List.of() : employeeIds
                )
        );
        return download(
                content,
                pdf ? MediaType.APPLICATION_PDF : XLSX,
                "payroll-attendance-" + report.from() + "_" + report.to() + (pdf ? ".pdf" : ".xlsx")
        );
    }

    @GetMapping("/admin/reports/performance")
    @PreAuthorize("hasAuthority('ROLE_ADMIN')")
    public ResponseEntity<byte[]> performanceReport(
            @RequestParam Long employeeId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @AuthenticationPrincipal AccountPrincipal actor
    ) {
        PerformanceReport report = attendanceReportService.performanceReport(employeeId, from, to);
        byte[] content = reportPdfExporter.performancePdf(report);
        auditLogService.record(
                actor.getEmployeeId(),
                "ATTENDANCE_REPORT_DOWNLOADED",
                "ATTENDANCE_REPORT",
                "PERFORMANCE",
                null,
                Map.of(
                        "format", ReportFormat.PDF.name(),
                        "from", from.toString(),
                        "to", to.toString(),
                        "employeeId", employeeId
                )
        );
        return download(content, MediaType.APPLICATION_PDF, "performance-" + from + "_" + to + ".pdf");
    }

    private ResponseEntity<byte[]> download(byte[] content, MediaType type, String filename) {
        return ResponseEntity.ok()
                .contentType(type)
                .cacheControl(CacheControl.noStore())
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .body(content);
    }
}
