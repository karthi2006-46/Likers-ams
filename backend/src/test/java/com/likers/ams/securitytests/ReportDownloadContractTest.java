package com.likers.ams.securitytests;

import com.likers.ams.audit.AuditLogService;
import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.auth.AuthEventService;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.common.api.GlobalExceptionHandler;
import com.likers.ams.employee.EmployeeNotFoundException;
import com.likers.ams.report.AttendanceReportService;
import com.likers.ams.report.PayrollReport;
import com.likers.ams.report.PayrollReportExcelExporter;
import com.likers.ams.report.PayrollReportRequest;
import com.likers.ams.report.PerformanceReport;
import com.likers.ams.report.ReportPdfExporter;
import com.likers.ams.report.ReportRangeException;
import com.likers.ams.report.api.AttendanceReportsController;
import com.likers.ams.security.AbsoluteSessionExpirationFilter;
import com.likers.ams.security.SecurityConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(
        classes = ReportDownloadContractTest.TestApplication.class,
        properties = {
                "ams.security.session.absolute-timeout=8h",
                "ams.security.login.max-failed-attempts=5",
                "ams.security.login.lockout-duration=15m",
                "ams.security.password.minimum-length=12",
                "ams.security.cors.allowed-origins=http://localhost:5173"
        }
)
@AutoConfigureMockMvc
class ReportDownloadContractTest {
    private static final Long EMPLOYEE_ID = 42L;
    private static final Long ADMIN_ID = 9L;
    private static final LocalDate FROM = LocalDate.of(2026, 12, 2);
    private static final LocalDate TO = LocalDate.of(2026, 12, 2);

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private AttendanceReportService attendanceReportService;
    @Autowired
    private PayrollReportExcelExporter payrollReportExcelExporter;
    @Autowired
    private ReportPdfExporter reportPdfExporter;
    @Autowired
    private AuditLogService auditLogService;

    @BeforeEach
    void resetSharedMocks() {
        // Spring keeps one mock bean per context, so clear stubs and interactions between tests.
        reset(attendanceReportService, payrollReportExcelExporter, reportPdfExporter, auditLogService);
    }

    @Test
    void employeeIsForbiddenOnEveryAdminReportEndpoint() throws Exception {
        mockMvc.perform(get("/api/v1/admin/reports/attendance")
                        .session(authenticatedSession())
                        .with(user(employeePrincipal()))
                        .param("period", "DAILY")
                        .param("date", "2026-12-02"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/admin/reports/payroll")
                        .session(authenticatedSession())
                        .with(user(employeePrincipal()))
                        .param("from", "2026-12-02")
                        .param("to", "2026-12-02"))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/admin/reports/performance")
                        .session(authenticatedSession())
                        .with(user(employeePrincipal()))
                        .param("employeeId", EMPLOYEE_ID.toString())
                        .param("from", "2026-12-02")
                        .param("to", "2026-12-02"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(attendanceReportService, auditLogService);
    }

    @Test
    void adminIsForbiddenOnTheEmployeeSelfReport() throws Exception {
        mockMvc.perform(get("/api/v1/reports/attendance")
                        .session(authenticatedSession())
                        .with(user(adminPrincipal()))
                        .param("period", "DAILY")
                        .param("date", "2026-12-02"))
                .andExpect(status().isForbidden());

        verifyNoInteractions(attendanceReportService);
    }

    @Test
    void invalidFormatIs400() throws Exception {
        mockMvc.perform(get("/api/v1/admin/reports/payroll")
                        .session(authenticatedSession())
                        .with(user(adminPrincipal()))
                        .param("from", "2026-12-02")
                        .param("to", "2026-12-02")
                        .param("format", "CSV"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_REQUEST"));

        verifyNoInteractions(attendanceReportService, auditLogService);
    }

    @Test
    void payrollXlsxDownloadIsAuditedOnceAndNotCached() throws Exception {
        PayrollReport report = payrollReport();
        byte[] content = {1, 2, 3};
        when(attendanceReportService.payrollReport(any(PayrollReportRequest.class), eq("admin")))
                .thenReturn(report);
        when(payrollReportExcelExporter.toExcel(report)).thenReturn(content);

        mockMvc.perform(get("/api/v1/admin/reports/payroll")
                        .session(authenticatedSession())
                        .with(user(adminPrincipal()))
                        .param("from", "2026-12-02")
                        .param("to", "2026-12-02"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"))
                .andExpect(header().string(HttpHeaders.CONTENT_DISPOSITION,
                        "attachment; filename=\"payroll-attendance-2026-12-02_2026-12-02.xlsx\""));

        verify(auditLogService, times(1)).record(
                eq(ADMIN_ID),
                eq("ATTENDANCE_REPORT_DOWNLOADED"),
                eq("ATTENDANCE_REPORT"),
                eq("PAYROLL"),
                isNull(),
                argThat(values -> "XLSX".equals(values.get("format")))
        );
        verify(reportPdfExporter, never()).payrollPdf(any());
    }

    @Test
    void payrollPdfDownloadIsAuditedOnce() throws Exception {
        PayrollReport report = payrollReport();
        when(attendanceReportService.payrollReport(any(PayrollReportRequest.class), eq("admin")))
                .thenReturn(report);
        when(reportPdfExporter.payrollPdf(report)).thenReturn(new byte[]{4, 5, 6});

        mockMvc.perform(get("/api/v1/admin/reports/payroll")
                        .session(authenticatedSession())
                        .with(user(adminPrincipal()))
                        .param("from", "2026-12-02")
                        .param("to", "2026-12-02")
                        .param("format", "PDF"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));

        verify(auditLogService, times(1)).record(
                eq(ADMIN_ID),
                eq("ATTENDANCE_REPORT_DOWNLOADED"),
                eq("ATTENDANCE_REPORT"),
                eq("PAYROLL"),
                isNull(),
                argThat(values -> "PDF".equals(values.get("format")))
        );
    }

    @Test
    void failedGenerationIsNotAudited() throws Exception {
        PayrollReport report = payrollReport();
        when(attendanceReportService.payrollReport(any(PayrollReportRequest.class), eq("admin")))
                .thenReturn(report);
        when(payrollReportExcelExporter.toExcel(report))
                .thenThrow(new IllegalStateException("The Excel report could not be generated."));

        mockMvc.perform(get("/api/v1/admin/reports/payroll")
                        .session(authenticatedSession())
                        .with(user(adminPrincipal()))
                        .param("from", "2026-12-02")
                        .param("to", "2026-12-02"))
                .andExpect(status().isInternalServerError());

        verifyNoInteractions(auditLogService);
    }

    @Test
    void performanceDownloadIsAuditedOnce() throws Exception {
        PerformanceReport report = performanceReport();
        when(attendanceReportService.performanceReport(EMPLOYEE_ID, FROM, TO)).thenReturn(report);
        when(reportPdfExporter.performancePdf(report)).thenReturn(new byte[]{7, 8, 9});

        mockMvc.perform(get("/api/v1/admin/reports/performance")
                        .session(authenticatedSession())
                        .with(user(adminPrincipal()))
                        .param("employeeId", EMPLOYEE_ID.toString())
                        .param("from", "2026-12-02")
                        .param("to", "2026-12-02"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.CACHE_CONTROL, "no-store"));

        verify(auditLogService, times(1)).record(
                eq(ADMIN_ID),
                eq("ATTENDANCE_REPORT_DOWNLOADED"),
                eq("ATTENDANCE_REPORT"),
                eq("PERFORMANCE"),
                isNull(),
                argThat(values -> "PDF".equals(values.get("format")))
        );
    }

    @Test
    void unknownPerformanceEmployeeIs404() throws Exception {
        when(attendanceReportService.performanceReport(99L, FROM, TO))
                .thenThrow(new EmployeeNotFoundException(99L));

        mockMvc.perform(get("/api/v1/admin/reports/performance")
                        .session(authenticatedSession())
                        .with(user(adminPrincipal()))
                        .param("employeeId", "99")
                        .param("from", "2026-12-02")
                        .param("to", "2026-12-02"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("EMPLOYEE_NOT_FOUND"));

        verifyNoInteractions(auditLogService);
    }

    @Test
    void dateRangeCapIs400() throws Exception {
        when(attendanceReportService.payrollReport(any(PayrollReportRequest.class), eq("admin")))
                .thenThrow(new ReportRangeException("The report range is limited to 92 days."));

        mockMvc.perform(get("/api/v1/admin/reports/payroll")
                        .session(authenticatedSession())
                        .with(user(adminPrincipal()))
                        .param("from", "2026-01-01")
                        .param("to", "2026-12-31"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORT_RANGE_INVALID"))
                .andExpect(jsonPath("$.message").value("The report range is limited to 92 days."));

        verifyNoInteractions(auditLogService);
    }

    @Test
    void employeeIdCapIs400() throws Exception {
        when(attendanceReportService.payrollReport(any(PayrollReportRequest.class), eq("admin")))
                .thenThrow(new ReportRangeException("The report is limited to 200 employees."));

        mockMvc.perform(get("/api/v1/admin/reports/payroll")
                        .session(authenticatedSession())
                        .with(user(adminPrincipal()))
                        .param("employeeIds", "1,2,3")
                        .param("from", "2026-12-02")
                        .param("to", "2026-12-02"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REPORT_RANGE_INVALID"))
                .andExpect(jsonPath("$.message").value("The report is limited to 200 employees."));

        verifyNoInteractions(auditLogService);
    }

    private PayrollReport payrollReport() {
        return new PayrollReport(
                FROM, TO, LocalDateTime.of(2026, 12, 2, 10, 0), "Asia/Kolkata", "admin",
                List.of(), List.of()
        );
    }

    private PerformanceReport performanceReport() {
        return new PerformanceReport(
                EMPLOYEE_ID, "Test Employee", FROM, TO,
                LocalDateTime.of(2026, 12, 2, 10, 0), "Asia/Kolkata",
                0, 0, 0, 0, 0.0,
                0, 0, 0, 0, 0,
                0, 0, 0, 0, 0, 0, 0,
                0, 0, List.of()
        );
    }

    private AccountPrincipal employeePrincipal() {
        return new AccountPrincipal(EMPLOYEE_ID, "employee-1", "Test Employee", EmployeeRole.EMPLOYEE, false);
    }

    private AccountPrincipal adminPrincipal() {
        return new AccountPrincipal(ADMIN_ID, "admin", "Admin", EmployeeRole.ADMIN, false);
    }

    private MockHttpSession authenticatedSession() {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(
                AbsoluteSessionExpirationFilter.SESSION_STARTED_AT_ATTRIBUTE,
                System.currentTimeMillis()
        );
        return session;
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration(exclude = {
            DataSourceAutoConfiguration.class,
            HibernateJpaAutoConfiguration.class,
            JpaRepositoriesAutoConfiguration.class
    })
    @Import({
            SecurityConfiguration.class,
            AttendanceReportsController.class,
            GlobalExceptionHandler.class,
            TestConfiguration.class
    })
    static class TestApplication {
    }

    @org.springframework.boot.test.context.TestConfiguration(proxyBeanMethods = false)
    static class TestConfiguration {
        @Bean
        org.springframework.security.authentication.AuthenticationProvider authenticationProvider() {
            return mock(org.springframework.security.authentication.AuthenticationProvider.class);
        }

        @Bean
        AuthEventService authEventService() {
            return mock(AuthEventService.class);
        }

        @Bean
        AttendanceReportService attendanceReportService() {
            return mock(AttendanceReportService.class);
        }

        @Bean
        PayrollReportExcelExporter payrollReportExcelExporter() {
            return mock(PayrollReportExcelExporter.class);
        }

        @Bean
        ReportPdfExporter reportPdfExporter() {
            return mock(ReportPdfExporter.class);
        }

        @Bean
        AuditLogService auditLogService() {
            return mock(AuditLogService.class);
        }
    }
}
