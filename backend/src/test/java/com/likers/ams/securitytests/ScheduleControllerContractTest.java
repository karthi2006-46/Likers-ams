package com.likers.ams.securitytests;

import com.likers.ams.auth.AuthEventService;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.holiday.HolidayManagementService;
import com.likers.ams.holiday.api.HolidayController;
import com.likers.ams.holiday.api.HolidayManagementExceptionHandler;
import com.likers.ams.schedule.ScheduleManagementService;
import com.likers.ams.schedule.api.ScheduleController;
import com.likers.ams.schedule.api.ScheduleManagementExceptionHandler;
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
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;

import java.util.List;

@SpringBootTest(
        classes = ScheduleControllerContractTest.TestApplication.class,
        properties = {
                "ams.security.session.absolute-timeout=8h",
                "ams.security.login.max-failed-attempts=5",
                "ams.security.login.lockout-duration=15m",
                "ams.security.password.minimum-length=12",
                "ams.security.sessionCookie.secure=false"
        }
)
@AutoConfigureMockMvc
class ScheduleControllerContractTest {
    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private ScheduleManagementService scheduleManagementService;
    @Autowired
    private HolidayManagementService holidayManagementService;

    @Test
    void adminCanListSchedules() throws Exception {
        when(scheduleManagementService.list(isNull(), any()))
                .thenReturn(new com.likers.ams.schedule.api.SchedulePageResponse(List.of(), 0, 20, 0, 0));
        mockMvc.perform(get("/api/v1/schedules")
                        .session(authenticatedSession())
                        .with(user(new TestPrincipal(EmployeeRole.ADMIN))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isArray());
    }

    @Test
    void employeeCannotAccessScheduleManagement() throws Exception {
        mockMvc.perform(get("/api/v1/schedules")
                        .session(authenticatedSession())
                        .with(user(new TestPrincipal(EmployeeRole.EMPLOYEE))))
                        .andExpect(status().isForbidden());
    }

    @Test
    void adminCanListHolidays() throws Exception {
        when(holidayManagementService.list(isNull(), isNull(), isNull(), any()))
                        .thenReturn(new com.likers.ams.holiday.api.HolidayPageResponse(List.of(), 0, 20, 0, 0));
        mockMvc.perform(get("/api/v1/holidays")
                                .session(authenticatedSession())
                                .with(user(new TestPrincipal(EmployeeRole.ADMIN))))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.content").isArray());
    }

    @Test
    void employeeCannotAccessHolidayManagement() throws Exception {
        mockMvc.perform(get("/api/v1/holidays")
                                .session(authenticatedSession())
                                .with(user(new TestPrincipal(EmployeeRole.EMPLOYEE))))
                        .andExpect(status().isForbidden());
    }

    @Test
    void scheduleCreationValidatesTheDefinitionBeforeCallingTheService() throws Exception {
        mockMvc.perform(post("/api/v1/schedules")
                                .session(authenticatedSession())
                                .with(user(new TestPrincipal(EmployeeRole.ADMIN)))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{}"))
                        .andExpect(status().isBadRequest());
    }

    @Test
    void scheduleCreationRequiresCsrf() throws Exception {
        mockMvc.perform(post("/api/v1/schedules")
                                .session(authenticatedSession())
                                .with(user(new TestPrincipal(EmployeeRole.ADMIN)))
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{}"))
                        .andExpect(status().isForbidden());
    }

    @Test
    void holidayListRejectsAnInvertedDateRange() throws Exception {
        mockMvc.perform(get("/api/v1/holidays")
                                .session(authenticatedSession())
                                .param("fromDate", "2027-12-31")
                                .param("toDate", "2027-01-01")
                                .with(user(new TestPrincipal(EmployeeRole.ADMIN))))
                        .andExpect(status().isBadRequest());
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
            ScheduleController.class,
            ScheduleManagementExceptionHandler.class,
            HolidayController.class,
            HolidayManagementExceptionHandler.class,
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
        ScheduleManagementService scheduleManagementService() {
            return org.mockito.Mockito.mock(ScheduleManagementService.class);
        }

        @Bean
        HolidayManagementService holidayManagementService() {
            return org.mockito.Mockito.mock(HolidayManagementService.class);
        }
    }

    private record TestPrincipal(EmployeeRole role) implements org.springframework.security.core.userdetails.UserDetails {
        @Override
        public java.util.Collection<? extends org.springframework.security.core.GrantedAuthority> getAuthorities() {
            return java.util.List.of(new org.springframework.security.core.authority.SimpleGrantedAuthority(
                    "ROLE_" + role.name()
            ));
        }

        @Override
        public String getPassword() {
            return "";
        }

        @Override
        public String getUsername() {
            return "test-user";
        }
    }
}
