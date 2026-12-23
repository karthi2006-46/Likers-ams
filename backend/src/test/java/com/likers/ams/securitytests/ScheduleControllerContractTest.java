package com.likers.ams.securitytests;

import com.likers.ams.auth.AuthEventService;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.holiday.HolidayManagementService;
import com.likers.ams.holiday.api.HolidayController;
import com.likers.ams.common.api.GlobalExceptionHandler;
import com.likers.ams.schedule.ScheduleManagementService;
import com.likers.ams.schedule.api.ScheduleController;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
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
                "ams.security.cors.allowed-origins=http://localhost:5173"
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
    void employeeCannotCreateSchedules() throws Exception {
        mockMvc.perform(post("/api/v1/schedules")
                                .session(authenticatedSession())
                                .with(user(new TestPrincipal(EmployeeRole.EMPLOYEE)))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {"name":"Weekday shift","scheduleType":"FIXED",
                                         "fixedStartTime":"09:00:00","fixedEndTime":"17:00:00",
                                         "workingDays":[1,2,3,4,5]}
                                        """))
                        .andExpect(status().isForbidden());
    }

    @Test
    void employeeCannotUpdateSchedules() throws Exception {
        mockMvc.perform(put("/api/v1/schedules/1")
                                .session(authenticatedSession())
                                .with(user(new TestPrincipal(EmployeeRole.EMPLOYEE)))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {"name":"Weekday shift","scheduleType":"FIXED",
                                         "fixedStartTime":"09:00:00","fixedEndTime":"17:00:00",
                                         "workingDays":[1,2,3,4,5]}
                                        """))
                        .andExpect(status().isForbidden());
    }

    @Test
    void employeeCannotActivateOrDeactivateSchedules() throws Exception {
        mockMvc.perform(patch("/api/v1/schedules/1/active")
                                .session(authenticatedSession())
                                .with(user(new TestPrincipal(EmployeeRole.EMPLOYEE)))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"active\":false}"))
                        .andExpect(status().isForbidden());
    }

    @Test
    void employeeCannotDeleteSchedules() throws Exception {
        mockMvc.perform(delete("/api/v1/schedules/1")
                        .session(authenticatedSession())
                        .with(user(new TestPrincipal(EmployeeRole.EMPLOYEE)))
                        .with(csrf()))
                .andExpect(status().isForbidden());
    }

    @Test
    void employeeCannotDeleteHolidays() throws Exception {
        mockMvc.perform(delete("/api/v1/holidays/1")
                        .session(authenticatedSession())
                        .with(user(new TestPrincipal(EmployeeRole.EMPLOYEE)))
                        .with(csrf()))
                .andExpect(status().isForbidden());
    }

    @Test
    void employeeCannotListScheduleAssignments() throws Exception {
        mockMvc.perform(get("/api/v1/schedules/1/assignments")
                                .session(authenticatedSession())
                                .with(user(new TestPrincipal(EmployeeRole.EMPLOYEE))))
                        .andExpect(status().isForbidden());
    }

    @Test
    void employeeCannotAssignSchedules() throws Exception {
        mockMvc.perform(post("/api/v1/schedules/1/assignments")
                                .session(authenticatedSession())
                                .with(user(new TestPrincipal(EmployeeRole.EMPLOYEE)))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"employeeId\":42,\"effectiveFrom\":\"2027-01-01\",\"effectiveTo\":null}"))
                        .andExpect(status().isForbidden());
    }

    @Test
    void employeeCannotCloseScheduleAssignments() throws Exception {
        mockMvc.perform(patch("/api/v1/schedules/assignments/1/end-date")
                                .session(authenticatedSession())
                                .with(user(new TestPrincipal(EmployeeRole.EMPLOYEE)))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"effectiveTo\":\"2027-06-30\"}"))
                        .andExpect(status().isForbidden());
    }

    @Test
    void employeeCannotCreateHolidays() throws Exception {
        mockMvc.perform(post("/api/v1/holidays")
                                .session(authenticatedSession())
                                .with(user(new TestPrincipal(EmployeeRole.EMPLOYEE)))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("""
                                        {"holidayDate":"2027-01-01","name":"New Year",
                                         "holidayType":"Company","appliesGlobally":true,"employeeIds":[]}
                                        """))
                        .andExpect(status().isForbidden());
    }

    @Test
    void employeeCannotChangeHolidayStatus() throws Exception {
        mockMvc.perform(patch("/api/v1/holidays/1/active")
                                .session(authenticatedSession())
                                .with(user(new TestPrincipal(EmployeeRole.EMPLOYEE)))
                                .with(csrf())
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"active\":false}"))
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
            GlobalExceptionHandler.class,
            HolidayController.class,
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

