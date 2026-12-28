package com.likers.ams.securitytests;

import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.auth.AuthEventService;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.common.api.GlobalExceptionHandler;
import com.likers.ams.report.AttendanceReportPeriod;
import com.likers.ams.report.CompanyPeriodResolver;
import com.likers.ams.security.AbsoluteSessionExpirationFilter;
import com.likers.ams.security.SecurityConfiguration;
import com.likers.ams.task.TaskExtensionService;
import com.likers.ams.task.TaskManagementService;
import com.likers.ams.task.TaskNotFoundException;
import com.likers.ams.task.TaskPriority;
import com.likers.ams.task.api.EmployeeCompletedExtensionResponse;
import com.likers.ams.task.api.EmployeeCompletedTaskDetailsResponse;
import com.likers.ams.task.api.EmployeeCompletedTaskResponse;
import com.likers.ams.task.api.EmployeeTaskController;
import com.likers.ams.task.api.TaskPageResponse;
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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(
        classes = EmployeeCompletedTasksContractTest.TestApplication.class,
        properties = {
                "ams.security.session.absolute-timeout=8h",
                "ams.security.login.max-failed-attempts=5",
                "ams.security.login.lockout-duration=15m",
                "ams.security.password.minimum-length=12",
                "ams.security.cors.allowed-origins=http://localhost:5173"
        }
)
@AutoConfigureMockMvc
class EmployeeCompletedTasksContractTest {
    private static final Long EMPLOYEE_ID = 42L;
    private static final Long ADMIN_ID = 7L;

    @Autowired private MockMvc mockMvc;
    @Autowired private TaskManagementService taskManagementService;

    @BeforeEach
    void resetServiceMock() {
        org.mockito.Mockito.reset(taskManagementService);
    }

    @Test
    void employeeCanReadOwnCompletedHistoryWithDefaultsAndPrincipalOnly() throws Exception {
        when(taskManagementService.employeeCompletedTasks(
                eq(EMPLOYEE_ID), eq(AttendanceReportPeriod.DAILY), isNull(), any()))
                .thenReturn(new TaskPageResponse<>(List.of(row()), 0, 20, 1, 1));

        mockMvc.perform(get("/api/v1/employee/tasks/completed")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE)))
                        .param("employeeId", "99"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].assignmentId").value(901))
                .andExpect(jsonPath("$.content[0].completedByName").value("Grace Hopper"))
                .andExpect(jsonPath("$.content[0].adminNote").value("Well done"))
                .andExpect(jsonPath("$.content[0].completedBy").doesNotExist())
                .andExpect(jsonPath("$.content[0].employeeId").doesNotExist())
                .andExpect(jsonPath("$.content[0].assignedEmployeeName").doesNotExist());

        verify(taskManagementService).employeeCompletedTasks(
                eq(EMPLOYEE_ID), eq(AttendanceReportPeriod.DAILY), isNull(), any());
    }

    @Test
    void employeeCanReadOwnCompletedDetailsWithCommentsAndTimerSegments() throws Exception {
        when(taskManagementService.employeeCompletedTaskDetails(EMPLOYEE_ID, 901L))
                .thenReturn(new EmployeeCompletedTaskDetailsResponse(
                        row(),
                        List.of(new EmployeeCompletedTaskDetailsResponse.EmployeeTaskCommentResponse(
                                "Done", LocalDateTime.parse("2026-12-05T18:00:00"))),
                        List.of(new EmployeeCompletedTaskDetailsResponse.EmployeeTaskTimerSegmentResponse(
                                LocalDateTime.parse("2026-12-05T17:00:00"),
                                LocalDateTime.parse("2026-12-05T18:00:00"),
                                3600
                        ))
                ));

        mockMvc.perform(get("/api/v1/employee/tasks/completed/901")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.task.taskTitle").value("Prepare release notes"))
                .andExpect(jsonPath("$.comments[0].commentText").value("Done"))
                .andExpect(jsonPath("$.comments[0].employeeName").doesNotExist())
                .andExpect(jsonPath("$.timerSegments[0].durationSeconds").value(3600))
                .andExpect(jsonPath("$.timerSegments[0].attendanceSessionId").doesNotExist());
    }

    @Test
    void detailsReturns404ForAnotherEmployeesOrUncompletedAssignment() throws Exception {
        when(taskManagementService.employeeCompletedTaskDetails(EMPLOYEE_ID, 902L))
                .thenThrow(new TaskNotFoundException(902L));

        mockMvc.perform(get("/api/v1/employee/tasks/completed/902")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("TASK_NOT_FOUND"));
    }

    @Test
    void adminGets403AndUnauthenticatedGets401() throws Exception {
        mockMvc.perform(get("/api/v1/employee/tasks/completed")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.ADMIN))))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/employee/tasks/completed/901")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.ADMIN))))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/employee/tasks/completed"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get("/api/v1/employee/tasks/completed/901"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void invalidPeriodOrDateReturns400() throws Exception {
        mockMvc.perform(get("/api/v1/employee/tasks/completed")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE)))
                        .param("period", "NOPE"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/v1/employee/tasks/completed")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE)))
                        .param("date", "2026-13-40"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void completedPathIsReadOnly() throws Exception {
        mockMvc.perform(post("/api/v1/employee/tasks/completed")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isMethodNotAllowed());
        mockMvc.perform(post("/api/v1/employee/tasks/completed/901")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isMethodNotAllowed());
        mockMvc.perform(patch("/api/v1/employee/tasks/completed/901")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isMethodNotAllowed());
        mockMvc.perform(delete("/api/v1/employee/tasks/completed/901")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE)))
                        .with(csrf()))
                .andExpect(status().isMethodNotAllowed());
    }

    private EmployeeCompletedTaskResponse row() {
        return new EmployeeCompletedTaskResponse(
                901L,
                "Prepare release notes",
                "Write the notes",
                "AMS",
                TaskPriority.MEDIUM,
                LocalDate.of(2026, 12, 5),
                LocalDateTime.parse("2026-12-05T20:00:00"),
                "Grace Hopper",
                "Well done",
                3600,
                false,
                List.of(new EmployeeCompletedExtensionResponse(
                        com.likers.ams.task.TaskExtensionStatus.APPROVED,
                        "Need more time",
                        LocalDateTime.parse("2026-12-04T10:00:00"),
                        LocalDateTime.parse("2026-12-04T12:00:00"),
                        "Approved"
                ))
        );
    }

    private AccountPrincipal principal(EmployeeRole role) {
        Long id = role == EmployeeRole.ADMIN ? ADMIN_ID : EMPLOYEE_ID;
        return new AccountPrincipal(id, role.name().toLowerCase(), "Test User", role, false);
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
            EmployeeTaskController.class,
            GlobalExceptionHandler.class,
            TestConfiguration.class
    })
    static class TestApplication {
    }

    @org.springframework.boot.test.context.TestConfiguration(proxyBeanMethods = false)
    static class TestConfiguration {
        @Bean
        AuthenticationProvider authenticationProvider() {
            return org.mockito.Mockito.mock(AuthenticationProvider.class);
        }

        @Bean
        AuthEventService authEventService() {
            return org.mockito.Mockito.mock(AuthEventService.class);
        }

        @Bean
        TaskManagementService taskManagementService() {
            return org.mockito.Mockito.mock(TaskManagementService.class);
        }

        @Bean
        TaskExtensionService taskExtensionService() {
            return org.mockito.Mockito.mock(TaskExtensionService.class);
        }

        @Bean
        CompanyPeriodResolver companyPeriodResolver() {
            return new CompanyPeriodResolver(
                    Clock.fixed(Instant.parse("2026-12-05T04:00:00Z"), ZoneOffset.UTC),
                    "Asia/Kolkata"
            );
        }
    }
}
