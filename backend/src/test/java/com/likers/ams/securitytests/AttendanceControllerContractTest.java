package com.likers.ams.securitytests;

import com.likers.ams.attendance.AttendanceDayType;
import com.likers.ams.attendance.AttendanceManagementService;
import com.likers.ams.attendance.AttendanceCorrectionRequestService;
import com.likers.ams.attendance.SignInHook;
import com.likers.ams.attendance.AttendanceReviewService;
import com.likers.ams.attendance.AttendanceExplanationDecision;
import com.likers.ams.attendance.AttendanceResponse;
import com.likers.ams.attendance.AttendanceState;
import com.likers.ams.attendance.api.AdminAttendanceController;
import com.likers.ams.attendance.api.AttendanceReviewSummaryResponse;
import com.likers.ams.attendance.api.AttendanceExplanationResponse;
import com.likers.ams.attendance.api.AttendanceReviewItem;
import com.likers.ams.attendance.api.AttendanceController;
import com.likers.ams.common.api.GlobalExceptionHandler;
import com.likers.ams.attendance.api.TeamAttendancePageResponse;
import com.likers.ams.audit.AuditLogPageResponse;
import com.likers.ams.audit.AuditLogQueryService;
import com.likers.ams.audit.AuditLogService;
import com.likers.ams.audit.api.AuditLogController;
import com.likers.ams.report.AttendanceReportPeriod;
import com.likers.ams.report.AttendanceReportResponse;
import com.likers.ams.report.AttendanceReportService;
import com.likers.ams.report.PayrollReportExcelExporter;
import com.likers.ams.report.ReportPdfExporter;
import com.likers.ams.report.api.AttendanceReportsController;
import com.likers.ams.workreport.WorkReportService;
import com.likers.ams.workreport.api.WorkReportController;
import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.auth.AuthEventService;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.security.AbsoluteSessionExpirationFilter;
import com.likers.ams.security.SecurityConfiguration;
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
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(
        classes = AttendanceControllerContractTest.TestApplication.class,
        properties = {
                "ams.security.session.absolute-timeout=8h",
                "ams.security.login.max-failed-attempts=5",
                "ams.security.login.lockout-duration=15m",
                "ams.security.password.minimum-length=12",
                "ams.security.cors.allowed-origins=http://localhost:5173"
        }
)
@AutoConfigureMockMvc
class AttendanceControllerContractTest {
    private static final Long EMPLOYEE_ID = 42L;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private AttendanceManagementService attendanceManagementService;
    @Autowired
    private AttendanceReviewService attendanceReviewService;
    @Autowired
    private AttendanceReportService attendanceReportService;
    @Autowired
    private AuditLogQueryService auditLogQueryService;
    @Autowired
    private SignInHook signInHook;
    @Autowired
    private WorkReportService workReportService;

    @Test
    void employeeCanReadOwnCurrentAttendanceState() throws Exception {
        when(attendanceManagementService.today(EMPLOYEE_ID)).thenReturn(new AttendanceResponse(
                701L,
                EMPLOYEE_ID,
                LocalDate.of(2026, 12, 5),
                LocalDateTime.of(2026, 12, 5, 5, 0),
                null,
                "Asia/Kolkata",
                AttendanceState.WORKING,
                3600,
                0,
                List.of(),
                AttendanceDayType.WORKING_DAY,
                null, null, null, null, 0, false, false, null
        ));

        mockMvc.perform(get("/api/v1/attendance/today")
                        .session(authenticatedSession())
                        .with(user(employeePrincipal())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.workday").value("2026-12-05"))
                .andExpect(jsonPath("$.state").value("WORKING"))
                .andExpect(jsonPath("$.workedSeconds").value(3600));

        verify(signInHook).onDashboardLoad(EMPLOYEE_ID);
    }

    @Test
    void employeeCanReadOwnAttendanceHistory() throws Exception {
        when(attendanceManagementService.history(eq(EMPLOYEE_ID), eq(LocalDate.of(2026, 12, 1)),
                eq(LocalDate.of(2026, 12, 5)), org.mockito.ArgumentMatchers.any()))
                .thenReturn(new PageImpl<AttendanceResponse>(
                        List.of(),
                        PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "workday")),
                        0
                ));
        mockMvc.perform(get("/api/v1/attendance/history")
                        .param("from", "2026-12-01")
                        .param("to", "2026-12-05")
                        .session(authenticatedSession())
                        .with(user(employeePrincipal())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.page").value(0));
    }

    @Test
    void employeeCanClockInWithCsrfProtection() throws Exception {
        when(attendanceManagementService.clockIn(EMPLOYEE_ID)).thenReturn(new AttendanceResponse(
                701L,
                EMPLOYEE_ID,
                LocalDate.of(2026, 12, 5),
                LocalDateTime.of(2026, 12, 5, 5, 0),
                null,
                "Asia/Kolkata",
                AttendanceState.WORKING,
                0,
                0,
                List.of(),
                AttendanceDayType.WORKING_DAY,
                null, null, null, null, 0, false, false, null
        ));

        mockMvc.perform(post("/api/v1/attendance/clock-in")
                        .session(authenticatedSession())
                        .with(user(employeePrincipal()))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("WORKING"));

        verify(attendanceManagementService).clockIn(EMPLOYEE_ID);
    }

    @Test
    void employeeCanClockOutWithCsrfProtection() throws Exception {
        when(attendanceManagementService.clockOut(EMPLOYEE_ID)).thenReturn(new AttendanceResponse(
                701L,
                EMPLOYEE_ID,
                LocalDate.of(2026, 12, 5),
                LocalDateTime.of(2026, 12, 4, 20, 0),
                LocalDateTime.of(2026, 12, 5, 4, 0),
                "Asia/Kolkata",
                AttendanceState.COMPLETED,
                28800,
                0,
                List.of(),
                AttendanceDayType.WORKING_DAY,
                null, null, null, null, 0, false, false, null
        ));

        mockMvc.perform(post("/api/v1/attendance/clock-out")
                        .session(authenticatedSession())
                        .with(user(employeePrincipal()))
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("COMPLETED"));

        verify(attendanceManagementService).clockOut(EMPLOYEE_ID);
    }

    @Test
    void employeeCanStartABreakWithCsrfProtection() throws Exception {
        when(attendanceManagementService.startBreak(EMPLOYEE_ID)).thenReturn(new AttendanceResponse(
                701L,
                EMPLOYEE_ID,
                LocalDate.of(2026, 12, 5),
                LocalDateTime.of(2026, 12, 5, 5, 0),
                null,
                "Asia/Kolkata",
                AttendanceState.ON_BREAK,
                3600,
                0,
                List.of(),
                AttendanceDayType.WORKING_DAY,
                null, null, null, null, 0, false, false, null
        ));

        mockMvc.perform(post("/api/v1/attendance/breaks/start")
                        .session(authenticatedSession())
                        .with(user(employeePrincipal()))
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("ON_BREAK"))
                .andExpect(jsonPath("$.breakSeconds").value(0))
                .andExpect(jsonPath("$.breaks").isArray());

        verify(attendanceManagementService).startBreak(EMPLOYEE_ID);
    }

    @Test
    void employeeCanEndABreakWithCsrfProtection() throws Exception {
        when(attendanceManagementService.endBreak(EMPLOYEE_ID, 801L)).thenReturn(new AttendanceResponse(
                701L,
                EMPLOYEE_ID,
                LocalDate.of(2026, 12, 5),
                LocalDateTime.of(2026, 12, 5, 5, 0),
                null,
                "Asia/Kolkata",
                AttendanceState.WORKING,
                3600,
                900,
                List.of(),
                AttendanceDayType.WORKING_DAY,
                null, null, null, null, 0, false, false, null
        ));

        mockMvc.perform(post("/api/v1/attendance/breaks/801/end")
                        .session(authenticatedSession())
                        .with(user(employeePrincipal()))
                        .with(csrf()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("WORKING"))
                .andExpect(jsonPath("$.breakSeconds").value(900));

        verify(attendanceManagementService).endBreak(EMPLOYEE_ID, 801L);
    }

    @Test
    void attendanceWritesRequireCsrf() throws Exception {
        mockMvc.perform(post("/api/v1/attendance/clock-in")
                        .session(authenticatedSession())
                        .with(user(employeePrincipal())))
                .andExpect(status().isForbidden());

        mockMvc.perform(post("/api/v1/attendance/breaks/start")
                        .session(authenticatedSession())
                        .with(user(employeePrincipal())))
                .andExpect(status().isForbidden());

        verify(attendanceManagementService, never()).clockIn(EMPLOYEE_ID);
        verify(attendanceManagementService, never()).startBreak(EMPLOYEE_ID);
    }

    @Test
    void adminCanUseSelfServiceAttendanceWithOwnIdentity() throws Exception {
        org.mockito.Mockito.clearInvocations(attendanceManagementService);
        AccountPrincipal admin = new AccountPrincipal(9L, "admin", "Admin", EmployeeRole.ADMIN, false);
        when(attendanceManagementService.history(eq(9L), org.mockito.ArgumentMatchers.isNull(),
                org.mockito.ArgumentMatchers.isNull(), org.mockito.ArgumentMatchers.any()))
                .thenReturn(org.springframework.data.domain.Page.empty());
        mockMvc.perform(get("/api/v1/attendance/today")
                        .session(authenticatedSession())
                        .with(user(admin)))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/attendance/history")
                        .session(authenticatedSession())
                        .with(user(admin)))
                .andExpect(status().isOk());
        mockMvc.perform(post("/api/v1/attendance/breaks/start")
                        .session(authenticatedSession())
                        .with(user(admin))
                        .with(csrf()))
                .andExpect(status().isOk());

        verify(attendanceManagementService).today(9L);
        verify(attendanceManagementService).history(
                eq(9L), org.mockito.ArgumentMatchers.isNull(),
                org.mockito.ArgumentMatchers.isNull(), org.mockito.ArgumentMatchers.any());
        verify(attendanceManagementService).startBreak(9L);
        // Identity always comes from the principal, never from a client-supplied id.
        verify(attendanceManagementService, never()).today(EMPLOYEE_ID);
        verify(attendanceManagementService, never()).startBreak(EMPLOYEE_ID);
    }

    @Test
    void adminCanReadTeamAttendanceSummary() throws Exception {
        when(attendanceManagementService.teamState(org.mockito.ArgumentMatchers.any()))
                .thenReturn(new TeamAttendancePageResponse(List.of(), 0, 20, 0, 0));
        mockMvc.perform(get("/api/v1/admin/attendance/team-state")
                        .session(authenticatedSession())
                        .with(user(new AccountPrincipal(9L, "admin", "Admin", EmployeeRole.ADMIN, false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.totalElements").value(0));
    }

    @Test
    void adminCanReadAttendanceReviewSummary() throws Exception {
        when(attendanceManagementService.reviewSummary()).thenReturn(new AttendanceReviewSummaryResponse(2));
        mockMvc.perform(get("/api/v1/admin/attendance/review-summary")
                        .session(authenticatedSession())
                        .with(user(new AccountPrincipal(9L, "admin", "Admin", EmployeeRole.ADMIN, false))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.needsReviewCount").value(2));
    }

    @Test
    void employeeCannotReadTeamAttendanceSummary() throws Exception {
        mockMvc.perform(get("/api/v1/admin/attendance/team-state")
                        .session(authenticatedSession())
                        .with(user(employeePrincipal())))
                .andExpect(status().isForbidden());
    }

    @Test
    void employeeCanSubmitExplanationForOwnSessionOnly() throws Exception {
        when(attendanceReviewService.submitExplanation(
                eq(EMPLOYEE_ID), eq(701L), org.mockito.ArgumentMatchers.any()
        )).thenReturn(new AttendanceExplanationResponse(
                81L, 701L, LocalDate.of(2026, 12, 5), "Clock-out terminal was unavailable",
                null, AttendanceExplanationDecision.PENDING, null,
                LocalDateTime.of(2026, 12, 5, 10, 0), null
        ));

        mockMvc.perform(post("/api/v1/attendance/701/explanation")
                        .session(authenticatedSession())
                        .with(user(employeePrincipal()))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"reason":"Clock-out terminal was unavailable"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.decision").value("PENDING"));

        verify(attendanceReviewService).submitExplanation(
                eq(EMPLOYEE_ID), eq(701L), org.mockito.ArgumentMatchers.any()
        );
    }

    @Test
    void adminCanFlagAttendanceForReview() throws Exception {
        when(attendanceReviewService.flagForReview(
                eq(701L), org.mockito.ArgumentMatchers.any(), eq(9L)
        )).thenReturn(new AttendanceReviewItem(
                701L, EMPLOYEE_ID, "Test Employee", "EMP-42",
                LocalDate.of(2026, 12, 5), LocalDateTime.of(2026, 12, 5, 4, 0),
                LocalDateTime.of(2026, 12, 5, 12, 0), "Times need verification", null
        ));

        mockMvc.perform(post("/api/v1/admin/attendance/sessions/701/review")
                        .session(authenticatedSession())
                        .with(user(new AccountPrincipal(9L, "admin", "Admin", EmployeeRole.ADMIN, false)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"reason":"Times need verification"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.attendanceSessionId").value(701));

        verify(attendanceReviewService).flagForReview(
                eq(701L), org.mockito.ArgumentMatchers.any(), eq(9L)
        );
    }

    @Test
    void adminCanCorrectACompletedSessionWithCsrfProtection() throws Exception {
        when(attendanceReviewService.correct(
                eq(701L), org.mockito.ArgumentMatchers.any(), eq(9L)
        )).thenReturn(new AttendanceResponse(
                701L, EMPLOYEE_ID, LocalDate.of(2026, 12, 5),
                LocalDateTime.of(2026, 12, 5, 8, 0), LocalDateTime.of(2026, 12, 5, 16, 0),
                "Asia/Kolkata", AttendanceState.COMPLETED, 28800, 0, List.of(),
                AttendanceDayType.WORKING_DAY, null, null, null, null, 0, false, false, null
        ));

        mockMvc.perform(put("/api/v1/admin/attendance/sessions/701/correction")
                        .session(authenticatedSession())
                        .with(user(new AccountPrincipal(9L, "admin", "Admin", EmployeeRole.ADMIN, false)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"clockInAtUtc":"2026-12-05T08:00:00",
                                 "clockOutAtUtc":"2026-12-05T16:00:00","reason":"Verified with records"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.clockOutAtUtc").value("2026-12-05T16:00:00"));

        verify(attendanceReviewService).correct(
                eq(701L), org.mockito.ArgumentMatchers.any(), eq(9L)
        );
    }

    @Test
    void employeeReportIsBoundToTheAuthenticatedEmployee() throws Exception {
        when(attendanceReportService.attendanceReport(
                AttendanceReportPeriod.WEEKLY, LocalDate.of(2026, 12, 2), EMPLOYEE_ID
        )).thenReturn(emptyReport(AttendanceReportPeriod.WEEKLY));

        mockMvc.perform(get("/api/v1/reports/attendance")
                        .session(authenticatedSession())
                        .with(user(employeePrincipal()))
                        .param("period", "WEEKLY")
                        .param("date", "2026-12-02"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalSessions").value(0));

        mockMvc.perform(get("/api/v1/admin/reports/attendance")
                        .session(authenticatedSession())
                        .with(user(employeePrincipal()))
                        .param("period", "WEEKLY")
                        .param("date", "2026-12-02"))
                .andExpect(status().isForbidden());

        verify(attendanceReportService).attendanceReport(
                AttendanceReportPeriod.WEEKLY, LocalDate.of(2026, 12, 2), EMPLOYEE_ID
        );
    }

    @Test
    void adminCanRequestAttendanceReportForAnEmployee() throws Exception {
        when(attendanceReportService.attendanceReport(
                AttendanceReportPeriod.DAILY, LocalDate.of(2026, 12, 2), EMPLOYEE_ID
        )).thenReturn(emptyReport(AttendanceReportPeriod.DAILY));

        mockMvc.perform(get("/api/v1/admin/reports/attendance")
                        .session(authenticatedSession())
                        .with(user(new AccountPrincipal(9L, "admin", "Admin", EmployeeRole.ADMIN, false)))
                        .param("period", "DAILY")
                        .param("date", "2026-12-02")
                        .param("employeeId", EMPLOYEE_ID.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.period").value("DAILY"));

        verify(attendanceReportService).attendanceReport(
                AttendanceReportPeriod.DAILY, LocalDate.of(2026, 12, 2), EMPLOYEE_ID
        );
    }

    @Test
    void auditSearchIsAdminOnlyAndPaginated() throws Exception {
        when(auditLogQueryService.search(
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 5),
                null,
                null,
                null,
                PageRequest.of(0, 50, Sort.by(Sort.Direction.DESC, "occurredAtUtc"))
        )).thenReturn(new AuditLogPageResponse(List.of(), 0, 50, 0, 0));

        mockMvc.perform(get("/api/v1/admin/audit")
                        .session(authenticatedSession())
                        .with(user(new AccountPrincipal(9L, "admin", "Admin", EmployeeRole.ADMIN, false)))
                        .param("from", "2026-12-01")
                        .param("to", "2026-12-05"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(0));

        mockMvc.perform(get("/api/v1/admin/audit")
                        .session(authenticatedSession())
                        .with(user(employeePrincipal())))
                .andExpect(status().isForbidden());

        verify(auditLogQueryService).search(
                LocalDate.of(2026, 12, 1),
                LocalDate.of(2026, 12, 5),
                null,
                null,
                null,
                PageRequest.of(0, 50, Sort.by(Sort.Direction.DESC, "occurredAtUtc"))
        );
    }

    private AttendanceReportResponse emptyReport(AttendanceReportPeriod period) {
        return new AttendanceReportResponse(
                period,
                LocalDate.of(2026, 12, 2),
                LocalDate.of(2026, 12, 2),
                LocalDateTime.of(2026, 12, 2, 0, 0),
                0,
                0,
                0,
                0,
                List.of()
        );
    }

    @Test
    void employeeCannotAccessAdminAttendanceReviewQueue() throws Exception {
        mockMvc.perform(get("/api/v1/admin/attendance/reviews")
                        .session(authenticatedSession())
                        .with(user(employeePrincipal())))
                .andExpect(status().isForbidden());
    }

    @Test
    void employeeCannotReadAdminAttendanceReviewSummary() throws Exception {
        mockMvc.perform(get("/api/v1/admin/attendance/review-summary")
                        .session(authenticatedSession())
                        .with(user(employeePrincipal())))
                .andExpect(status().isForbidden());
    }

    @Test
    void employeeCannotFlagAttendanceForReview() throws Exception {
        mockMvc.perform(post("/api/v1/admin/attendance/sessions/1/review")
                        .session(authenticatedSession())
                        .with(user(employeePrincipal()))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"test\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void employeeCannotDecideAnAttendanceExplanation() throws Exception {
        mockMvc.perform(post("/api/v1/admin/attendance/explanations/1/decision")
                        .session(authenticatedSession())
                        .with(user(employeePrincipal()))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"decision\":\"ACCEPTED\",\"reason\":\"test\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void employeeCannotCorrectAttendance() throws Exception {
        mockMvc.perform(put("/api/v1/admin/attendance/sessions/1/correction")
                        .session(authenticatedSession())
                        .with(user(employeePrincipal()))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"clockInAtUtc":"2026-12-05T08:00:00",
                                 "clockOutAtUtc":"2026-12-05T16:30:00","reason":"test"}
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    void employeeCannotReadTheBusinessAuditLog() throws Exception {
        mockMvc.perform(get("/api/v1/admin/audit")
                        .session(authenticatedSession())
                        .with(user(employeePrincipal())))
                .andExpect(status().isForbidden());
    }

    @Test
    void employeeCannotReadAdminAttendanceReports() throws Exception {
        mockMvc.perform(get("/api/v1/admin/reports/attendance")
                        .session(authenticatedSession())
                        .with(user(employeePrincipal()))
                        .param("period", "DAILY")
                        .param("date", "2026-12-05"))
                .andExpect(status().isForbidden());
    }

    @Test
    void employeeHistoryUsesOnlyTheAuthenticatedEmployee() throws Exception {
        clearInvocations(attendanceManagementService);
        when(attendanceManagementService.history(eq(EMPLOYEE_ID), isNull(), isNull(), any()))
                .thenReturn(org.springframework.data.domain.Page.empty());

        mockMvc.perform(get("/api/v1/attendance/history")
                        .session(authenticatedSession())
                        .with(user(employeePrincipal()))
                        .param("employeeId", "99"))
                .andExpect(status().isOk());

        verify(attendanceManagementService).history(eq(EMPLOYEE_ID), isNull(), isNull(), any());
        verify(attendanceManagementService, never()).history(eq(99L), any(), any(), any());
    }

    @Test
    void adminWithAScheduleGetsOnlyTheirOwnSelfServiceData() throws Exception {
        Long adminId = 9L;
        clearInvocations(attendanceManagementService, signInHook);
        when(attendanceManagementService.today(adminId))
                .thenReturn(attendanceResponseFor(adminId));
        when(attendanceManagementService.history(eq(adminId), isNull(), isNull(), any()))
                .thenReturn(org.springframework.data.domain.Page.empty());

        mockMvc.perform(get("/api/v1/attendance/today")
                        .session(authenticatedSession())
                        .with(user(adminPrincipal())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.employeeId").value(adminId));
        mockMvc.perform(get("/api/v1/attendance/history")
                        .session(authenticatedSession())
                        .with(user(adminPrincipal())))
                .andExpect(status().isOk());

        verify(attendanceManagementService).today(adminId);
        verify(attendanceManagementService).history(eq(adminId), isNull(), isNull(), any());
        verify(signInHook).onDashboardLoad(adminId);

        // Employee-only correction endpoints stay closed to Admins.
        mockMvc.perform(get("/api/v1/attendance/corrections")
                        .session(authenticatedSession())
                        .with(user(adminPrincipal())))
                .andExpect(status().isForbidden());
    }

    @Test
    void employeeCannotReadAdminWorkReports() throws Exception {
        mockMvc.perform(get("/api/v1/admin/work-reports")
                        .session(authenticatedSession())
                        .with(user(employeePrincipal())))
                .andExpect(status().isForbidden());
    }

    private AttendanceResponse attendanceResponseFor(Long employeeId) {
        return new AttendanceResponse(
                null,
                employeeId,
                LocalDate.of(2026, 12, 5),
                null,
                null,
                "Asia/Kolkata",
                AttendanceState.NOT_STARTED,
                0,
                0,
                List.of(),
                AttendanceDayType.WORKING_DAY,
                null,
                null,
                null,
                null,
                0,
                false,
                false,
                null
        );
    }

    private AccountPrincipal adminPrincipal() {
        return new AccountPrincipal(9L, "admin", "Admin", EmployeeRole.ADMIN, false);
    }

    private AccountPrincipal employeePrincipal() {
        return new AccountPrincipal(EMPLOYEE_ID, "employee-1", "Test Employee", EmployeeRole.EMPLOYEE, false);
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
            AttendanceController.class,
            AdminAttendanceController.class,
            AttendanceReportsController.class,
            AuditLogController.class,
            WorkReportController.class,
            GlobalExceptionHandler.class,
            TestConfiguration.class
    })
    static class TestApplication {
    }

    @org.springframework.boot.test.context.TestConfiguration(proxyBeanMethods = false)
    static class TestConfiguration {
        @Bean
        org.springframework.security.authentication.AuthenticationProvider authenticationProvider() {
            return org.mockito.Mockito.mock(org.springframework.security.authentication.AuthenticationProvider.class);
        }

        @Bean
        AuthEventService authEventService() {
            return org.mockito.Mockito.mock(AuthEventService.class);
        }

        @Bean
        AttendanceManagementService attendanceManagementService() {
            return org.mockito.Mockito.mock(AttendanceManagementService.class);
        }

        @Bean
        AttendanceReviewService attendanceReviewService() {
        return org.mockito.Mockito.mock(AttendanceReviewService.class);
        }

        @Bean
        SignInHook signInHook() {
            return org.mockito.Mockito.mock(SignInHook.class);
        }

        @Bean
        AttendanceCorrectionRequestService attendanceCorrectionRequestService() {
            return org.mockito.Mockito.mock(AttendanceCorrectionRequestService.class);
        }

        @Bean
        AttendanceReportService attendanceReportService() {
            return org.mockito.Mockito.mock(AttendanceReportService.class);
        }

        @Bean
        PayrollReportExcelExporter payrollReportExcelExporter() {
            return org.mockito.Mockito.mock(PayrollReportExcelExporter.class);
        }

        @Bean
        ReportPdfExporter reportPdfExporter() {
            return org.mockito.Mockito.mock(ReportPdfExporter.class);
        }

        @Bean
        AuditLogService auditLogService() {
            return org.mockito.Mockito.mock(AuditLogService.class);
        }

        @Bean
        AuditLogQueryService auditLogQueryService() {
            return org.mockito.Mockito.mock(AuditLogQueryService.class);
        }

        @Bean
        WorkReportService workReportService() {
            return org.mockito.Mockito.mock(WorkReportService.class);
        }

        @Bean
        com.likers.ams.report.CompanyPeriodResolver companyPeriodResolver(java.time.Clock clock) {
            return new com.likers.ams.report.CompanyPeriodResolver(clock, "Asia/Kolkata");
        }
    }
}
