package com.likers.ams.securitytests;

import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.auth.AuthEventService;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.leave.LeaveManagementService;
import com.likers.ams.leave.api.AdminLeaveController;
import com.likers.ams.leave.api.EmployeeLeaveController;
import com.likers.ams.common.api.GlobalExceptionHandler;
import com.likers.ams.leave.api.LeavePageResponse;
import com.likers.ams.notification.NotificationService;
import com.likers.ams.notification.api.NotificationController;
import com.likers.ams.notification.api.NotificationPageResponse;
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
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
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
        classes = LeaveControllerContractTest.TestApplication.class,
        properties = {
                "ams.security.session.absolute-timeout=8h",
                "ams.security.login.max-failed-attempts=5",
                "ams.security.login.lockout-duration=15m",
                "ams.security.password.minimum-length=12",
                "ams.security.cors.allowed-origins=http://localhost:5173"
        }
)
@AutoConfigureMockMvc
class LeaveControllerContractTest {
    private static final Long EMPLOYEE_ID = 42L;
    private static final Long ADMIN_ID = 9L;

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private LeaveManagementService leaveManagementService;
    @Autowired
    private NotificationService notificationService;

    @Test
    void employeeCanOnlyReadOwnLeave() throws Exception {
        when(leaveManagementService.list(eq(EMPLOYEE_ID), any(), any(), any()))
                .thenReturn(new LeavePageResponse(List.of(), 0, 20, 0, 0));

        mockMvc.perform(get("/api/v1/leaves")
                        .session(authenticatedSession())
                        .with(user(employeePrincipal())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());

        verify(leaveManagementService).list(eq(EMPLOYEE_ID), eq(null), eq(null), any());
        mockMvc.perform(get("/api/v1/admin/leaves")
                        .session(authenticatedSession())
                        .with(user(employeePrincipal())))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanReadTeamLeaveButEmployeeCannotScheduleLeave() throws Exception {
        when(leaveManagementService.list(eq(null), any(), any(), any()))
                .thenReturn(new LeavePageResponse(List.of(), 0, 20, 0, 0));

        mockMvc.perform(get("/api/v1/admin/leaves")
                        .session(authenticatedSession())
                        .with(user(adminPrincipal())))
                .andExpect(status().isOk());

        mockMvc.perform(post("/api/v1/admin/leaves")
                        .session(authenticatedSession())
                        .with(user(employeePrincipal()))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"employeeId":42,"leaveTypeId":13,
                                 "startsOn":"2026-12-10","endsOn":"2026-12-12","reason":"Planned"}
                                """))
                .andExpect(status().isForbidden());

        verify(leaveManagementService, never()).schedule(any(), any());
    }

    @Test
    void employeeCannotSubmitLeaveRequest() throws Exception {
        mockMvc.perform(post("/api/v1/leaves")
                        .session(authenticatedSession())
                        .with(user(employeePrincipal()))
                        .with(csrf()))
                .andExpect(status().isMethodNotAllowed());
    }

    @Test
    void employeeCannotCreateLeaveTypes() throws Exception {
        mockMvc.perform(post("/api/v1/admin/leave-types")
                        .session(authenticatedSession())
                        .with(user(employeePrincipal()))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Casual\",\"payTreatment\":\"PAID\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void employeeCannotUpdateLeaveTypes() throws Exception {
        mockMvc.perform(put("/api/v1/admin/leave-types/1")
                        .session(authenticatedSession())
                        .with(user(employeePrincipal()))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Casual\",\"payTreatment\":\"PAID\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void employeeCannotUpdateScheduledLeave() throws Exception {
        mockMvc.perform(put("/api/v1/admin/leaves/1")
                        .session(authenticatedSession())
                        .with(user(employeePrincipal()))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"leaveTypeId":13,"startsOn":"2026-12-10","endsOn":"2026-12-12","reason":"Planned"}
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    void employeeCannotCancelScheduledLeave() throws Exception {
        mockMvc.perform(post("/api/v1/admin/leaves/1/cancel")
                        .session(authenticatedSession())
                        .with(user(employeePrincipal()))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"test\"}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void notificationListIsScopedToAuthenticatedEmployee() throws Exception {
        when(notificationService.list(eq(EMPLOYEE_ID), any(), any(), any(), any()))
                .thenReturn(new NotificationPageResponse(List.of(), 0, 20, 0, 0));

        mockMvc.perform(get("/api/v1/notifications")
                        .session(authenticatedSession())
                        .with(user(employeePrincipal())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());

        verify(notificationService).list(eq(EMPLOYEE_ID), any(), any(), any(), any());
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
            AdminLeaveController.class,
            EmployeeLeaveController.class,
            NotificationController.class,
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
        LeaveManagementService leaveManagementService() {
            return org.mockito.Mockito.mock(LeaveManagementService.class);
        }

        @Bean
        NotificationService notificationService() {
            return org.mockito.Mockito.mock(NotificationService.class);
        }

        @Bean
        com.likers.ams.report.CompanyPeriodResolver companyPeriodResolver(java.time.Clock clock) {
            return new com.likers.ams.report.CompanyPeriodResolver(clock, "Asia/Kolkata");
        }
    }
}
