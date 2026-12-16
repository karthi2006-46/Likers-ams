package com.likers.ams.securitytests;

import com.likers.ams.attendance.AttendanceBreak;
import com.likers.ams.attendance.AttendanceBreakRepository;
import com.likers.ams.attendance.AttendanceCalculationService;
import com.likers.ams.attendance.AttendanceCalendarService;
import com.likers.ams.attendance.AttendanceCorrectionRequestService;
import com.likers.ams.attendance.AttendanceDayResultRepository;
import com.likers.ams.attendance.AttendanceManagementService;
import com.likers.ams.attendance.AttendanceReviewService;
import com.likers.ams.attendance.AttendanceSession;
import com.likers.ams.attendance.AttendanceSessionRepository;
import com.likers.ams.attendance.SignInHook;
import com.likers.ams.attendance.api.AttendanceController;
import com.likers.ams.audit.AuditLogService;
import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.auth.AuthEventService;
import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.auth.PasswordChangeService;
import com.likers.ams.auth.api.AuthController;
import com.likers.ams.common.api.GlobalExceptionHandler;
import com.likers.ams.holiday.HolidayRepository;
import com.likers.ams.leave.ScheduledLeaveRepository;
import com.likers.ams.notification.NotificationService;
import com.likers.ams.schedule.ScheduleManagementService;
import com.likers.ams.schedule.ScheduleType;
import com.likers.ams.schedule.api.ScheduleResponse;
import com.likers.ams.security.SecurityConfiguration;
import com.likers.ams.task.TaskTimerService;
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
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.AuthenticationProvider;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end flow over the real controllers and attendance service (repositories mocked):
 * login -> automatic clock-in -> sign-out blocked while on a break (409, session kept)
 * -> end break -> sign-out clocks out and invalidates the session.
 */
@SpringBootTest(
        classes = SignInOutIntegrationTest.TestApplication.class,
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
class SignInOutIntegrationTest {
    private static final Long EMPLOYEE_ID = 42L;
    private static final Long SESSION_ID = 701L;
    private static final Long BREAK_ID = 801L;
    private static final Instant NOW = Instant.parse("2026-12-05T04:00:00Z"); // 09:30 IST
    private static final LocalDate WORKDAY = LocalDate.of(2026, 12, 5);

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private AttendanceSessionRepository attendanceSessionRepository;
    @Autowired
    private AttendanceBreakRepository attendanceBreakRepository;
    @Autowired
    private EmployeeAccountRepository employeeAccountRepository;
    @Autowired
    private ScheduleManagementService scheduleManagementService;
    @Autowired
    private TaskTimerService taskTimerService;

    @Test
    void signInClocksInAndSignOutIsBlockedUntilTheBreakEnds() throws Exception {
        EmployeeAccount employee = new EmployeeAccount();
        employee.setId(EMPLOYEE_ID);
        employee.setRole(EmployeeRole.EMPLOYEE);
        employee.setActive(true);
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(employee));
        when(attendanceSessionRepository
                .findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.empty());
        when(scheduleManagementService.resolveForEmployeeWorkday(eq(EMPLOYEE_ID), any()))
                .thenReturn(Optional.of(fixedSchedule()));
        when(attendanceSessionRepository
                .findByEmployee_IdAndWorkdayOrderByClockInAtUtcAsc(eq(EMPLOYEE_ID), any()))
                .thenReturn(List.of());
        when(attendanceSessionRepository.saveAndFlush(any(AttendanceSession.class))).thenAnswer(invocation -> {
            AttendanceSession session = invocation.getArgument(0);
            session.setId(SESSION_ID);
            return session;
        });

        // Sign in: the hook clocks in automatically.
        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"loginId":"employee-1","password":"correct-password"}
                                """))
                .andExpect(status().isOk())
                .andReturn();
        MockHttpSession session = (MockHttpSession) loginResult.getRequest().getSession(false);
        assertThat(session).isNotNull();
        verify(attendanceSessionRepository).saveAndFlush(any(AttendanceSession.class));

        AttendanceSession openSession = new AttendanceSession();
        openSession.setId(SESSION_ID);
        openSession.setEmployee(employee);
        openSession.setWorkday(WORKDAY);
        openSession.setClockInAtUtc(LocalDateTime.of(2026, 12, 5, 3, 30));
        openSession.setTimezoneId("Asia/Kolkata");
        when(attendanceSessionRepository
                .findFirstByEmployee_IdAndClockOutAtUtcIsNullOrderByWorkdayDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(openSession));

        // Start a break.
        when(attendanceBreakRepository
                .findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(EMPLOYEE_ID))
                .thenReturn(Optional.empty());
        when(attendanceBreakRepository.findByAttendanceSession_IdOrderByStartedAtUtcAsc(SESSION_ID))
                .thenReturn(List.of());
        when(attendanceBreakRepository.saveAndFlush(any(AttendanceBreak.class))).thenAnswer(invocation -> {
            AttendanceBreak attendanceBreak = invocation.getArgument(0);
            attendanceBreak.setId(BREAK_ID);
            return attendanceBreak;
        });
        mockMvc.perform(post("/api/v1/attendance/breaks/start")
                        .session(session)
                        .with(csrf()))
                .andExpect(status().isOk());

        AttendanceBreak openBreak = new AttendanceBreak();
        openBreak.setId(BREAK_ID);
        openBreak.setAttendanceSession(openSession);
        openBreak.setEmployee(employee);
        openBreak.setStartedAtUtc(LocalDateTime.of(2026, 12, 5, 3, 45));
        when(attendanceBreakRepository
                .findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(EMPLOYEE_ID))
                .thenReturn(Optional.of(openBreak));

        // Sign out while on a break: rejected and the session stays valid.
        mockMvc.perform(post("/api/v1/auth/logout").session(session).with(csrf()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ATTENDANCE_CONFLICT"));
        mockMvc.perform(get("/api/v1/auth/me").session(session))
                .andExpect(status().isOk());
        assertThat(openSession.getClockOutAtUtc()).isNull();

        // End the break.
        when(attendanceBreakRepository
                .findByIdAndAttendanceSession_IdAndEmployee_Id(BREAK_ID, SESSION_ID, EMPLOYEE_ID))
                .thenReturn(Optional.of(openBreak));
        when(attendanceBreakRepository
                .findFirstByEmployee_IdAndEndedAtUtcIsNullOrderByStartedAtUtcDesc(EMPLOYEE_ID))
                .thenReturn(Optional.empty());
        when(attendanceBreakRepository.findByAttendanceSession_IdOrderByStartedAtUtcAsc(SESSION_ID))
                .thenReturn(List.of(openBreak));
        mockMvc.perform(post("/api/v1/attendance/breaks/{breakId}/end", BREAK_ID)
                        .session(session)
                        .with(csrf()))
                .andExpect(status().isOk());

        // Sign out now clocks out and invalidates the session.
        mockMvc.perform(post("/api/v1/auth/logout").session(session).with(csrf()))
                .andExpect(status().isNoContent());
        assertThat(openSession.getClockOutAtUtc()).isNotNull();
        assertThat(session.isInvalid()).isTrue();
        verify(taskTimerService).stopForClockOut(eq(EMPLOYEE_ID), eq(SESSION_ID), any());
    }

    private ScheduleResponse fixedSchedule() {
        return new ScheduleResponse(
                17L,
                "Fixed 9-18",
                ScheduleType.FIXED,
                LocalTime.of(9, 0),
                LocalTime.of(18, 0),
                null,
                null,
                null,
                10,
                null,
                List.of(1, 2, 3, 4, 5, 6, 7),
                true,
                LocalDateTime.of(2026, 1, 1, 0, 0),
                LocalDateTime.of(2026, 1, 1, 0, 0)
        );
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration(exclude = {
            DataSourceAutoConfiguration.class,
            HibernateJpaAutoConfiguration.class,
            JpaRepositoriesAutoConfiguration.class
    })
    @Import({
            SecurityConfiguration.class,
            AuthController.class,
            AttendanceController.class,
            SignInHook.class,
            AttendanceManagementService.class,
            AttendanceCalculationService.class,
            AttendanceCalendarService.class,
            GlobalExceptionHandler.class,
            TestConfiguration.class
    })
    static class TestApplication {
    }

    @org.springframework.boot.test.context.TestConfiguration(proxyBeanMethods = false)
    static class TestConfiguration {
        @Bean
        @Primary
        Clock fixedClock() {
            return Clock.fixed(NOW, ZoneOffset.UTC);
        }

        @Bean
        AttendanceSessionRepository attendanceSessionRepository() {
            return org.mockito.Mockito.mock(AttendanceSessionRepository.class);
        }

        @Bean
        AttendanceBreakRepository attendanceBreakRepository() {
            return org.mockito.Mockito.mock(AttendanceBreakRepository.class);
        }

        @Bean
        AttendanceDayResultRepository attendanceDayResultRepository() {
            return org.mockito.Mockito.mock(AttendanceDayResultRepository.class);
        }

        @Bean
        EmployeeAccountRepository employeeAccountRepository() {
            return org.mockito.Mockito.mock(EmployeeAccountRepository.class);
        }

        @Bean
        ScheduleManagementService scheduleManagementService() {
            return org.mockito.Mockito.mock(ScheduleManagementService.class);
        }

        @Bean
        ScheduledLeaveRepository scheduledLeaveRepository() {
            return org.mockito.Mockito.mock(ScheduledLeaveRepository.class);
        }

        @Bean
        HolidayRepository holidayRepository() {
            return org.mockito.Mockito.mock(HolidayRepository.class);
        }

        @Bean
        TaskTimerService taskTimerService() {
            return org.mockito.Mockito.mock(TaskTimerService.class);
        }

        @Bean
        AuditLogService auditLogService() {
            return org.mockito.Mockito.mock(AuditLogService.class);
        }

        @Bean
        NotificationService notificationService() {
            return org.mockito.Mockito.mock(NotificationService.class);
        }

        @Bean
        AttendanceReviewService attendanceReviewService() {
            return org.mockito.Mockito.mock(AttendanceReviewService.class);
        }

        @Bean
        AttendanceCorrectionRequestService attendanceCorrectionRequestService() {
            return org.mockito.Mockito.mock(AttendanceCorrectionRequestService.class);
        }

        @Bean
        PasswordChangeService passwordChangeService() {
            return org.mockito.Mockito.mock(PasswordChangeService.class);
        }

        @Bean
        AuthEventService authEventService() {
            return org.mockito.Mockito.mock(AuthEventService.class);
        }

        @Bean
        @Primary
        AuthenticationProvider testAuthenticationProvider() {
            return new AuthenticationProvider() {
                @Override
                public Authentication authenticate(Authentication authentication) {
                    if (!"employee-1".equals(authentication.getName())
                            || !"correct-password".equals(authentication.getCredentials())) {
                        throw new BadCredentialsException("Authentication failed");
                    }
                    AccountPrincipal principal = new AccountPrincipal(
                            EMPLOYEE_ID,
                            authentication.getName(),
                            "Test Employee",
                            EmployeeRole.EMPLOYEE,
                            false
                    );
                    List<SimpleGrantedAuthority> authorities = new ArrayList<>();
                    principal.getAuthorities().forEach(authority ->
                            authorities.add((SimpleGrantedAuthority) authority));
                    return UsernamePasswordAuthenticationToken.authenticated(
                            principal,
                            null,
                            authorities
                    );
                }

                @Override
                public boolean supports(Class<?> authentication) {
                    return UsernamePasswordAuthenticationToken.class.isAssignableFrom(authentication);
                }
            };
        }
    }
}
