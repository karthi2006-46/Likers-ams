package com.likers.ams.securitytests;

import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.auth.AuthEventService;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.employee.EmployeeManagementService;
import com.likers.ams.employee.api.EmployeeController;
import com.likers.ams.employee.api.EmployeeResponse;
import com.likers.ams.employee.api.EmployeePageResponse;
import com.likers.ams.security.SecurityConfiguration;
import com.likers.ams.security.AbsoluteSessionExpirationFilter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.mock.web.MockHttpSession;

import java.time.LocalDateTime;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(
        classes = EmployeeControllerContractTest.TestApplication.class,
        properties = {
                "ams.security.session.absolute-timeout=8h",
                "ams.security.login.max-failed-attempts=5",
                "ams.security.login.lockout-duration=15m",
                "ams.security.password.minimum-length=12",
                "ams.security.cors.allowed-origins=http://localhost:5173"
        }
)
@AutoConfigureMockMvc
class EmployeeControllerContractTest {
    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private EmployeeManagementService employeeManagementService;

    @Test
    void employeeRoleCannotAccessAdminEmployeeManagement() throws Exception {
        mockMvc.perform(get("/api/v1/employees")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE))))
                .andExpect(status().isForbidden());
    }

    @Test
    void employeeRoleCannotReadAnotherEmployeesRecord() throws Exception {
        mockMvc.perform(get("/api/v1/employees/42")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE))))
                .andExpect(status().isForbidden());
    }

    @Test
    void employeeRoleCannotCreateEmployees() throws Exception {
        mockMvc.perform(post("/api/v1/employees")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"loginId":"employee-1","employeeCode":"EMP-1","email":"employee@example.test",
                                 "firstName":"Test","lastName":"Employee","department":"Engineering",
                                 "designation":"Developer","initialPassword":"temporary-passphrase"}
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    void employeeRoleCannotUpdateEmployees() throws Exception {
        mockMvc.perform(put("/api/v1/employees/42")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"loginId":"employee-1","employeeCode":"EMP-1","email":"employee@example.test",
                                 "firstName":"Test","lastName":"Employee","department":"Engineering",
                                 "designation":"Developer"}
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    void employeeRoleCannotChangeEmployeeActiveStatus() throws Exception {
        mockMvc.perform(patch("/api/v1/employees/42/active")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.EMPLOYEE)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"active\":false}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanCreateEmployeeWithCsrfAndReceivesNoCredentialData() throws Exception {
        EmployeeResponse response = new EmployeeResponse(
                42L, "employee-1", "EMP-1", "employee@example.test", "Test", "Employee",
                "Engineering", "Developer", true, LocalDateTime.parse("2026-12-05T10:00:00"),
                LocalDateTime.parse("2026-12-05T10:00:00")
        );
        when(employeeManagementService.create(any(), eq(7L))).thenReturn(response);

        mockMvc.perform(post("/api/v1/employees")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.ADMIN)))
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "loginId":"employee-1",
                                  "employeeCode":"EMP-1",
                                  "email":"employee@example.test",
                                  "firstName":"Test",
                                  "lastName":"Employee",
                                  "department":"Engineering",
                                  "designation":"Developer",
                                  "initialPassword":"temporary-passphrase"
                                }
                                """))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/employees/42"))
                .andExpect(jsonPath("$.id").value(42))
                .andExpect(jsonPath("$.active").value(true))
                .andExpect(jsonPath("$.initialPassword").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());

        verify(employeeManagementService).create(any(), eq(7L));
    }

    @Test
    void employeeCreationRequiresCsrf() throws Exception {
        mockMvc.perform(post("/api/v1/employees")
                        .session(authenticatedSession())
                        .with(user(principal(EmployeeRole.ADMIN)))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminCanListEmployeesWithPageMetadata() throws Exception {
        when(employeeManagementService.list(eq("dev"), eq(true), any()))
                .thenReturn(new EmployeePageResponse(List.of(), 0, 20, 0, 0));

        mockMvc.perform(get("/api/v1/employees")
                        .session(authenticatedSession())
                        .param("search", "dev")
                        .param("active", "true")
                        .with(user(principal(EmployeeRole.ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray())
                .andExpect(jsonPath("$.page").value(0))
                .andExpect(jsonPath("$.size").value(20));
    }

    private AccountPrincipal principal(EmployeeRole role) {
        return new AccountPrincipal(7L, "admin-1", "Test Admin", role, false);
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
    @ComponentScan(
            basePackages = "com.likers.ams.employee.api",
            useDefaultFilters = false,
            includeFilters = @ComponentScan.Filter(
                    type = FilterType.ASSIGNABLE_TYPE,
                    classes = EmployeeController.class
            )
    )
    @Import({SecurityConfiguration.class, TestConfiguration.class})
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
        EmployeeManagementService employeeManagementService() {
            return org.mockito.Mockito.mock(EmployeeManagementService.class);
        }

        @Bean
        com.likers.ams.notification.WelcomeEmailService welcomeEmailService() {
            return org.mockito.Mockito.mock(com.likers.ams.notification.WelcomeEmailService.class);
        }

    }
}
