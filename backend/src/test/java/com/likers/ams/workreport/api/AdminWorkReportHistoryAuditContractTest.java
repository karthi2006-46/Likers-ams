package com.likers.ams.workreport.api;

import com.likers.ams.attendance.AttendanceCalendarService;
import com.likers.ams.audit.AuditLogService;
import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.security.AbsoluteSessionExpirationFilter;
import com.likers.ams.workreport.AdminWorkReportHistoryService;
import com.likers.ams.workreport.WorkReportHistory;
import com.likers.ams.workreport.WorkReportHistoryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Flag-on counterpart to AdminWorkReportHistoryControllerContractTest. */
@SpringBootTest(
        classes = AdminWorkReportHistoryControllerContractTest.TestApplication.class,
        properties = {
                "ams.security.session.absolute-timeout=8h",
                "ams.security.login.max-failed-attempts=5",
                "ams.security.login.lockout-duration=15m",
                "ams.security.password.minimum-length=12",
                "ams.security.cors.allowed-origins=http://localhost:5173",
                "ams.company-time-zone=Asia/Kolkata",
                "ams.work-report-history.audit-admin-views=true"
        }
)
@AutoConfigureMockMvc
class AdminWorkReportHistoryAuditContractTest {
    @Autowired private MockMvc mockMvc;
    @Autowired private WorkReportHistoryRepository historyRepository;
    @Autowired private EmployeeAccountRepository employeeAccountRepository;
    @Autowired private AttendanceCalendarService attendanceCalendarService;
    @Autowired private AuditLogService auditLogService;

    @BeforeEach
    void setUp() {
        reset(historyRepository, employeeAccountRepository, attendanceCalendarService, auditLogService);
        WorkReportHistory row = new WorkReportHistory();
        row.setId(7L);
        row.setEmployeeId(42L);
        row.setReportDate(LocalDate.of(2026, 12, 29));
        row.setSummary("Sensitive summary text");
        row.setTomorrowPlan("Private plan");
        row.setItemsJson(List.of(Map.of("title", "Private item", "minutes", 30, "status", "COMPLETED")));
        row.setSentAtUtc(LocalDateTime.of(2026, 12, 29, 13, 0));
        row.setCreatedAtUtc(row.getSentAtUtc());
        when(historyRepository.findById(7L)).thenReturn(Optional.of(row));
        when(historyRepository.findByReportDateBetweenOrderByReportDateDescSentAtUtcDescIdDesc(
                any(), any(), any())).thenReturn(new PageImpl<>(List.of()));
        when(historyRepository.findForSummary(any(), any(), any())).thenReturn(List.of());
        when(historyRepository.findEmployeeIdsByReportDate(any())).thenReturn(List.of());
        when(employeeAccountRepository.findById(42L)).thenReturn(Optional.empty());
        when(employeeAccountRepository.findByRoleAndActiveTrue(
                eq(EmployeeRole.EMPLOYEE), any())).thenReturn(new PageImpl<>(List.of()));
    }

    @Test
    void detailsViewWritesOneContentFreeAuditEntryAndOtherViewsDoNot() throws Exception {
        mockMvc.perform(get("/api/v1/admin/work-report-history/7")
                        .session(authenticatedSession())
                        .with(user(principal())))
                .andExpect(status().isOk());
        verify(auditLogService, times(1)).record(
                eq(42L),
                eq(AdminWorkReportHistoryService.AUDIT_ACTION),
                eq(AdminWorkReportHistoryService.AUDIT_ENTITY_TYPE),
                eq("7"),
                isNull(),
                isNull());
        verifyNoMoreInteractions(auditLogService);

        mockMvc.perform(get("/api/v1/admin/work-report-history")
                        .session(authenticatedSession())
                        .with(user(principal())))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/admin/work-report-history/missing")
                        .session(authenticatedSession())
                        .with(user(principal())))
                .andExpect(status().isOk());
        verifyNoMoreInteractions(auditLogService);
    }

    private AccountPrincipal principal() {
        return new AccountPrincipal(42L, "admin-1", "Admin", EmployeeRole.ADMIN, false);
    }

    private MockHttpSession authenticatedSession() {
        MockHttpSession session = new MockHttpSession();
        session.setAttribute(
                AbsoluteSessionExpirationFilter.SESSION_STARTED_AT_ATTRIBUTE,
                System.currentTimeMillis()
        );
        return session;
    }
}
