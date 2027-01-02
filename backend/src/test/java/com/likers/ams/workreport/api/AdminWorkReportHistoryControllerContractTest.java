package com.likers.ams.workreport.api;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.likers.ams.attendance.AttendanceCalendarService;
import com.likers.ams.audit.AuditLogService;
import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.auth.AuthEventService;
import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.auth.PasswordPolicy;
import com.likers.ams.common.api.GlobalExceptionHandler;
import com.likers.ams.report.CompanyPeriodResolver;
import com.likers.ams.security.AbsoluteSessionExpirationFilter;
import com.likers.ams.security.SecurityConfiguration;
import com.likers.ams.workreport.AdminWorkReportHistoryService;
import com.likers.ams.workreport.WorkReportHistory;
import com.likers.ams.workreport.WorkReportHistoryRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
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
import org.springframework.context.annotation.Primary;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(
        classes = AdminWorkReportHistoryControllerContractTest.TestApplication.class,
        properties = {
                "ams.security.session.absolute-timeout=8h",
                "ams.security.login.max-failed-attempts=5",
                "ams.security.login.lockout-duration=15m",
                "ams.security.password.minimum-length=12",
                "ams.security.cors.allowed-origins=http://localhost:5173",
                "ams.company-time-zone=Asia/Kolkata"
        }
)
@AutoConfigureMockMvc
class AdminWorkReportHistoryControllerContractTest {
    private static final String LIST = "/api/v1/admin/work-report-history";
    private static final String DETAIL = "/api/v1/admin/work-report-history/7";
    private static final String MISSING = "/api/v1/admin/work-report-history/missing";

    @Autowired private MockMvc mockMvc;
    @Autowired private WorkReportHistoryRepository historyRepository;
    @Autowired private EmployeeAccountRepository employeeAccountRepository;
    @Autowired private AttendanceCalendarService attendanceCalendarService;
    @Autowired private AuditLogService auditLogService;

    @BeforeEach
    void setUp() {
        reset(historyRepository, employeeAccountRepository, attendanceCalendarService, auditLogService);
        when(historyRepository.findByReportDateBetweenOrderByReportDateDescSentAtUtcDescIdDesc(
                any(), any(), any())).thenReturn(new PageImpl<>(List.of()));
        when(historyRepository.findByEmployeeIdAndReportDateBetweenOrderByReportDateDescSentAtUtcDescIdDesc(
                any(), any(), any(), any())).thenReturn(new PageImpl<>(List.of()));
        when(historyRepository.findForSummary(any(), any(), any())).thenReturn(List.of());
        when(historyRepository.findById(7L)).thenReturn(Optional.of(sampleReport()));
        when(historyRepository.findEmployeeIdsByReportDate(any())).thenReturn(List.of());
        when(employeeAccountRepository.findById(42L)).thenReturn(Optional.of(employee(42L, "EMP-42")));
        when(employeeAccountRepository.findAllById(any())).thenReturn(List.of());
        when(employeeAccountRepository.findByRoleAndActiveTrue(
                eq(EmployeeRole.EMPLOYEE), any())).thenReturn(new PageImpl<>(List.of()));
    }

    @Test
    void authorizationMatrixAndGetOnly() throws Exception {
        for (String path : List.of(LIST, DETAIL, MISSING)) {
            mockMvc.perform(get(path).session(authenticatedSession())
                            .with(user(principal(EmployeeRole.ADMIN))))
                    .andExpect(status().isOk());
            mockMvc.perform(get(path).session(authenticatedSession())
                            .with(user(principal(EmployeeRole.EMPLOYEE))))
                    .andExpect(status().isForbidden());
            mockMvc.perform(get(path).with(csrf()))
                    .andExpect(status().isUnauthorized());

            mockMvc.perform(post(path).session(authenticatedSession())
                            .with(user(principal(EmployeeRole.ADMIN))).with(csrf())
                            .contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isMethodNotAllowed());
            mockMvc.perform(put(path).session(authenticatedSession())
                            .with(user(principal(EmployeeRole.ADMIN))).with(csrf())
                            .contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isMethodNotAllowed());
            mockMvc.perform(patch(path).session(authenticatedSession())
                            .with(user(principal(EmployeeRole.ADMIN))).with(csrf())
                            .contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isMethodNotAllowed());
            mockMvc.perform(delete(path).session(authenticatedSession())
                            .with(user(principal(EmployeeRole.ADMIN))).with(csrf()))
                    .andExpect(status().isMethodNotAllowed());
        }
    }

    @Test
    void periodBoundariesUseCompanyPeriodResolver() throws Exception {
        assertRange("period=WEEKLY&date=2026-12-30",
                LocalDate.of(2026, 12, 28), LocalDate.of(2027, 1, 3));
        assertRange("period=MONTHLY&date=2026-02-28",
                LocalDate.of(2026, 2, 1), LocalDate.of(2026, 2, 28));
        assertRange("period=MONTHLY&date=2024-02-29",
                LocalDate.of(2024, 2, 1), LocalDate.of(2024, 2, 29));
        assertRange("period=YEARLY&date=2024-12-31",
                LocalDate.of(2024, 1, 1), LocalDate.of(2024, 12, 31));
        assertRange("period=DAILY&date=2026-12-30",
                LocalDate.of(2026, 12, 30), LocalDate.of(2026, 12, 30));
    }

    @Test
    void employeeFilterStableOrderSummaryAndSafeFields() throws Exception {
        when(historyRepository.findByEmployeeIdAndReportDateBetweenOrderByReportDateDescSentAtUtcDescIdDesc(
                eq(42L), eq(LocalDate.of(2026, 12, 29)), eq(LocalDate.of(2026, 12, 29)), any()))
                .thenReturn(new PageImpl<>(List.of(report(9L, 42L, "2026-12-29", "13:00"),
                        report(8L, 42L, "2026-12-29", "12:00"))));
        when(employeeAccountRepository.findAllById(any()))
                .thenReturn(List.of(employee(42L, "EMP-42")));
        WorkReportHistory summaryRow = sampleReport();
        when(historyRepository.findForSummary(
                eq(LocalDate.of(2026, 12, 29)), eq(LocalDate.of(2026, 12, 29)), eq(42L)))
                .thenReturn(List.of(summaryRow));

        mockMvc.perform(get(LIST).param("period", "DAILY").param("date", "2026-12-29")
                        .param("employeeId", "42").session(authenticatedSession())
                        .with(user(principal(EmployeeRole.ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(9))
                .andExpect(jsonPath("$.content[1].id").value(8))
                .andExpect(jsonPath("$.content[0].employeeName").value("Ada Lovelace"))
                .andExpect(jsonPath("$.content[0].employeeCode").value("EMP-42"))
                .andExpect(jsonPath("$.content[0].department").value("Engineering"))
                .andExpect(jsonPath("$.content[0].itemCount").value(4))
                .andExpect(jsonPath("$.content[0].completedCount").value(1))
                .andExpect(jsonPath("$.content[0].inProgressCount").value(1))
                .andExpect(jsonPath("$.content[0].notStartedCount").value(1))
                .andExpect(jsonPath("$.content[0].blockedCount").value(1))
                .andExpect(jsonPath("$.content[0].tomorrowPlanPresent").value(true))
                .andExpect(jsonPath("$.content[0].sentAtCompanyTime")
                        .value("29 Dec 2026, 18:30 Asia/Kolkata"))
                .andExpect(jsonPath("$.summary.totalReports").value(1))
                .andExpect(jsonPath("$.summary.distinctEmployees").value(1))
                .andExpect(jsonPath("$.summary.completed").value(1))
                .andExpect(jsonPath("$.summary.inProgress").value(1))
                .andExpect(jsonPath("$.summary.notStarted").value(1))
                .andExpect(jsonPath("$.summary.blocked").value(1))
                .andExpect(jsonPath("$.content[0].passwordHash").doesNotExist())
                .andExpect(jsonPath("$.content[0].loginId").doesNotExist())
                .andExpect(jsonPath("$.content[0].email").doesNotExist());

        verify(historyRepository, times(1)).findForSummary(
                eq(LocalDate.of(2026, 12, 29)), eq(LocalDate.of(2026, 12, 29)), eq(42L));
    }

    @Test
    void badParamsReturn400() throws Exception {
        for (String query : List.of(
                "size=101", "size=0", "page=-1", "employeeId=0", "employeeId=-5",
                "period=BOGUS", "date=2026-13-40", "date=not-a-date")) {
            mockMvc.perform(get(LIST + "?" + query).session(authenticatedSession())
                            .with(user(principal(EmployeeRole.ADMIN))))
                    .andExpect(status().isBadRequest());
        }
        mockMvc.perform(get(MISSING + "?date=not-a-date").session(authenticatedSession())
                        .with(user(principal(EmployeeRole.ADMIN))))
                .andExpect(status().isBadRequest());
    }

    @Test
    void defaultDateIsTodayInCompanyTimezone() throws Exception {
        mockMvc.perform(get(LIST).session(authenticatedSession())
                        .with(user(principal(EmployeeRole.ADMIN))))
                .andExpect(status().isOk());
        verify(historyRepository).findByReportDateBetweenOrderByReportDateDescSentAtUtcDescIdDesc(
                eq(LocalDate.of(2026, 12, 30)), eq(LocalDate.of(2026, 12, 30)), any(Pageable.class));
        mockMvc.perform(get(MISSING).session(authenticatedSession())
                        .with(user(principal(EmployeeRole.ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.date").value("2026-12-30"));
    }

    @Test
    void detailsReturnFullStoredReportAndUnknownIdReturns404() throws Exception {
        mockMvc.perform(get(DETAIL).session(authenticatedSession())
                        .with(user(principal(EmployeeRole.ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(7))
                .andExpect(jsonPath("$.employee.employeeCode").value("EMP-42"))
                .andExpect(jsonPath("$.employee.firstName").value("Ada"))
                .andExpect(jsonPath("$.employee.department").value("Engineering"))
                .andExpect(jsonPath("$.employee.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.summary").value("Finished the release checklist"))
                .andExpect(jsonPath("$.items[0].title").value("Checklist"))
                .andExpect(jsonPath("$.items[0].minutes").value(45))
                .andExpect(jsonPath("$.items[0].status").value("COMPLETED"))
                .andExpect(jsonPath("$.items[0].systemStatus").value("DONE"))
                .andExpect(jsonPath("$.tomorrowPlan").value("Review sign-off"))
                .andExpect(jsonPath("$.attendance.netWorkTime").value("8h 13m"))
                .andExpect(jsonPath("$.attendance.breakTime").value("1h 00m"))
                .andExpect(jsonPath("$.sentAtCompanyTime").value("29 Dec 2026, 18:30 Asia/Kolkata"));

        when(historyRepository.findById(999L)).thenReturn(Optional.empty());
        mockMvc.perform(get(LIST + "/999").session(authenticatedSession())
                        .with(user(principal(EmployeeRole.ADMIN))))
                .andExpect(status().isNotFound());
    }

    @Test
    void missingListReusesAttendanceCalendarAndExcludesLeaveHolidayWeeklyOffAndSubmitted()
            throws Exception {
        when(employeeAccountRepository.findByRoleAndActiveTrue(
                eq(EmployeeRole.EMPLOYEE), any()))
                .thenReturn(new PageImpl<>(List.of(
                        employee(1L, "EMP-01"), employee(2L, "EMP-02"),
                        employee(3L, "EMP-03"), employee(4L, "EMP-04"),
                        employee(5L, "EMP-05"))));
        when(historyRepository.findEmployeeIdsByReportDate(LocalDate.of(2026, 12, 30)))
                .thenReturn(List.of(1L));
        when(attendanceCalendarService.isWorkingDay(eq(2L), eq(LocalDate.of(2026, 12, 30))))
                .thenReturn(true);
        when(attendanceCalendarService.isWorkingDay(eq(3L), eq(LocalDate.of(2026, 12, 30))))
                .thenReturn(false); // leave
        when(attendanceCalendarService.isWorkingDay(eq(4L), eq(LocalDate.of(2026, 12, 30))))
                .thenReturn(false); // holiday
        when(attendanceCalendarService.isWorkingDay(eq(5L), eq(LocalDate.of(2026, 12, 30))))
                .thenReturn(false); // weekly off

        mockMvc.perform(get(MISSING).param("date", "2026-12-30").session(authenticatedSession())
                        .with(user(principal(EmployeeRole.ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.date").value("2026-12-30"))
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].employeeId").value(2))
                .andExpect(jsonPath("$.content[0].employeeCode").value("EMP-02"))
                .andExpect(jsonPath("$.content[0].employeeName").value("Ada Lovelace"))
                .andExpect(jsonPath("$.content[0].department").value("Engineering"));
        verify(attendanceCalendarService, times(4)).isWorkingDay(any(), eq(LocalDate.of(2026, 12, 30)));
        verify(employeeAccountRepository, never()).findAllById(any());
    }

    @Test
    void noReportContentInLogsAndNoAuditByDefault() throws Exception {
        Logger root = (Logger) LoggerFactory.getLogger(org.slf4j.Logger.ROOT_LOGGER_NAME);
        Level originalLevel = root.getLevel();
        root.setLevel(Level.DEBUG);
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        root.addAppender(appender);
        try {
            WorkReportHistory row = sampleReport();
            row.setSummary("<script>SECRET-SUMMARY-123</script>");
            when(historyRepository.findById(7L)).thenReturn(Optional.of(row));

            mockMvc.perform(get(DETAIL).session(authenticatedSession())
                            .with(user(principal(EmployeeRole.ADMIN))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.summary").value("<script>SECRET-SUMMARY-123</script>"));
            assertThat(appender.list).isNotEmpty().allSatisfy(event ->
                    assertThat(event.getFormattedMessage())
                            .doesNotContain("SECRET-SUMMARY-123"));
            verifyNoMoreInteractions(auditLogService);
        } finally {
            root.setLevel(originalLevel);
            root.detachAppender(appender);
            appender.stop();
        }
    }

    private void assertRange(String query, LocalDate from, LocalDate to) throws Exception {
        mockMvc.perform(get(LIST + "?" + query).session(authenticatedSession())
                        .with(user(principal(EmployeeRole.ADMIN))))
                .andExpect(status().isOk());
        verify(historyRepository).findByReportDateBetweenOrderByReportDateDescSentAtUtcDescIdDesc(
                eq(from), eq(to), any(Pageable.class));
    }

    private WorkReportHistory sampleReport() {
        return report(7L, 42L, "2026-12-29", "13:00");
    }

    private WorkReportHistory report(Long id, Long employeeId, String date, String utcTime) {
        WorkReportHistory row = new WorkReportHistory();
        row.setId(id);
        row.setEmployeeId(employeeId);
        row.setReportDate(LocalDate.parse(date));
        row.setSummary("Finished the release checklist");
        row.setTomorrowPlan("Review sign-off");
        row.setItemsJson(List.of(
                Map.of("title", "Checklist", "project", "Platform", "priority", "HIGH",
                        "minutes", 45, "note", "Done", "status", "COMPLETED", "systemStatus", "DONE"),
                Map.of("title", "API", "minutes", 30, "status", "IN_PROGRESS"),
                Map.of("title", "Docs", "minutes", 15, "status", "NOT_STARTED"),
                Map.of("title", "Vendor", "minutes", 0, "status", "BLOCKED")
        ));
        row.setAttendanceJson(Map.of("recorded", true, "loginTime", "9h 13m",
                "breakTime", "1h 00m", "netWorkTime", "8h 13m", "lateBy", "On time",
                "overtime", "None"));
        row.setSentAtUtc(LocalDateTime.parse(date + "T" + utcTime + ":00"));
        row.setCreatedAtUtc(row.getSentAtUtc());
        return row;
    }

    private EmployeeAccount employee(Long id, String code) {
        EmployeeAccount account = new EmployeeAccount();
        account.setId(id);
        account.setEmployeeCode(code);
        account.setFirstName("Ada");
        account.setLastName("Lovelace");
        account.setDepartment("Engineering");
        account.setDesignation("Engineer");
        account.setRole(EmployeeRole.EMPLOYEE);
        account.setPasswordHash("$2a$10$never-expose-this-hash");
        return account;
    }

    private AccountPrincipal principal(EmployeeRole role) {
        return new AccountPrincipal(42L, "admin-1", "Ada Lovelace", role, false);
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
            GlobalExceptionHandler.class,
            AdminWorkReportHistoryController.class,
            AdminWorkReportHistoryService.class,
            CompanyPeriodResolver.class,
            PasswordPolicy.class,
            TestConfiguration.class
    })
    static class TestApplication {
    }

    @org.springframework.boot.test.context.TestConfiguration(proxyBeanMethods = false)
    static class TestConfiguration {
        @Bean
        @Primary
        Clock fixedClock() {
            // 2026-12-30 09:30 Asia/Kolkata, a Wednesday.
            return Clock.fixed(Instant.parse("2026-12-30T04:00:00Z"), ZoneOffset.UTC);
        }

        @Bean
        AuthenticationProvider authenticationProvider() {
            return org.mockito.Mockito.mock(AuthenticationProvider.class);
        }

        @Bean
        AuthEventService authEventService() {
            return org.mockito.Mockito.mock(AuthEventService.class);
        }

        @Bean
        WorkReportHistoryRepository workReportHistoryRepository() {
            return org.mockito.Mockito.mock(WorkReportHistoryRepository.class);
        }

        @Bean
        EmployeeAccountRepository employeeAccountRepository() {
            return org.mockito.Mockito.mock(EmployeeAccountRepository.class);
        }

        @Bean
        AttendanceCalendarService attendanceCalendarService() {
            return org.mockito.Mockito.mock(AttendanceCalendarService.class);
        }

        @Bean
        AuditLogService auditLogService() {
            return org.mockito.Mockito.mock(AuditLogService.class);
        }
    }
}
