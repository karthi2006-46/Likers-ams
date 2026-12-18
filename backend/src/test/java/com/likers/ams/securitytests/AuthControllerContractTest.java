package com.likers.ams.securitytests;

import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.auth.AuthEventService;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.auth.PasswordChangeService;
import com.likers.ams.security.SecurityConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.autoconfigure.data.jpa.JpaRepositoriesAutoConfiguration;
import org.springframework.boot.autoconfigure.jdbc.DataSourceAutoConfiguration;
import org.springframework.boot.autoconfigure.orm.jpa.HibernateJpaAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.FilterType;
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

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(
        classes = AuthControllerContractTest.TestApplication.class,
        properties = {
                "ams.security.session.absolute-timeout=8h",
                "ams.security.login.max-failed-attempts=5",
                "ams.security.login.lockout-duration=15m",
                "ams.security.password.minimum-length=12",
                "ams.security.cors.allowed-origins=http://localhost:5173"
        }
)
@AutoConfigureMockMvc
class AuthControllerContractTest {
    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private PasswordChangeService passwordChangeService;
    @Autowired
    private AuthEventService authEventService;
    @Autowired
    private com.likers.ams.attendance.SignInHook signInHook;
    @Autowired
    private com.likers.ams.attendance.AttendanceManagementService attendanceManagementService;

    @BeforeEach
    void resetMocks() {
        reset(passwordChangeService, authEventService, signInHook, attendanceManagementService);
    }

    @Test
    void csrfEndpointIssuesTokenBoundToServerSession() throws Exception {
        MvcResult result = mockMvc.perform(get("/api/v1/auth/csrf"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andReturn();

        assertThat(result.getRequest().getSession(false)).isNotNull();
    }

    @Test
    void loginCreatesSessionThatCanReadOwnAuthenticationState() throws Exception {
        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"loginId":"employee-1","password":"correct-password"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.loginId").value("employee-1"))
                .andExpect(jsonPath("$.role").value("EMPLOYEE"))
                .andExpect(jsonPath("$.mustChangePassword").value(false))
                .andReturn();

        MockHttpSession session = (MockHttpSession) loginResult.getRequest().getSession(false);
        assertThat(session).isNotNull();

        mockMvc.perform(get("/api/v1/auth/me").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.loginId").value("employee-1"));
    }

    @Test
    void loginRequiresCsrfToken() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"loginId":"employee-1","password":"correct-password"}
                                """))
                .andExpect(status().isForbidden());
    }

    @Test
    void invalidCredentialsReturnGenericUnauthorizedResponse() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"loginId":"employee-1","password":"wrong-password"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid login ID or password."));
    }

    @Test
    void logoutInvalidatesAuthenticatedSession() throws Exception {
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

        mockMvc.perform(post("/api/v1/auth/logout")
                        .with(csrf())
                        .session(session))
                .andExpect(status().isNoContent());

        assertThat(session.isInvalid()).isTrue();
        verify(authEventService).record(42L, "employee-1", com.likers.ams.auth.AuthEventType.LOGOUT);
        org.mockito.Mockito.verify(authEventService, org.mockito.Mockito.never())
                .record(42L, "employee-1", com.likers.ams.auth.AuthEventType.SESSION_EXPIRED);
    }

    @Test
    void logoutClocksOutEmployeeAttendance() throws Exception {
        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"loginId":"employee-1","password":"correct-password"}
                                """))
                .andExpect(status().isOk())
                .andReturn();
        MockHttpSession session = (MockHttpSession) loginResult.getRequest().getSession(false);

        mockMvc.perform(post("/api/v1/auth/logout").with(csrf()).session(session))
                .andExpect(status().isNoContent());

        verify(attendanceManagementService).signOut(42L);
    }

    @Test
    void logoutIsRejectedWhileABreakIsActiveAndKeepsTheSession() throws Exception {
        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"loginId":"employee-1","password":"correct-password"}
                                """))
                .andExpect(status().isOk())
                .andReturn();
        MockHttpSession session = (MockHttpSession) loginResult.getRequest().getSession(false);
        org.mockito.Mockito.doThrow(new com.likers.ams.attendance.AttendanceConflictException(
                        "End the active break before Clock Out."))
                .when(attendanceManagementService).signOut(42L);

        mockMvc.perform(post("/api/v1/auth/logout").with(csrf()).session(session))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ATTENDANCE_CONFLICT"));

        mockMvc.perform(get("/api/v1/auth/me").session(session))
                .andExpect(status().isOk());
        assertThat(session.isInvalid()).isFalse();
    }

    @Test
    void successfulLoginStartsAutomaticClockIn() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"loginId":"employee-1","password":"correct-password"}
                                """))
                .andExpect(status().isOk());

        verify(signInHook).onSignIn(42L);
    }

    @Test
    void temporaryPasswordLoginDoesNotClockIn() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"loginId":"temporary-employee","password":"correct-password"}
                                """))
                .andExpect(status().isOk());

        org.mockito.Mockito.verifyNoInteractions(signInHook);
    }

    @Test
    void passwordChangeInvalidatesSessionAndDelegatesPolicyEnforcement() throws Exception {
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

        mockMvc.perform(post("/api/v1/auth/password/change")
                        .with(csrf())
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"currentPassword":"temporary-password","newPassword":"new-long-passphrase"}
                                """))
                .andExpect(status().isNoContent());

        verify(passwordChangeService).changePassword(
                org.mockito.ArgumentMatchers.any(AccountPrincipal.class),
                org.mockito.ArgumentMatchers.eq("temporary-password"),
                org.mockito.ArgumentMatchers.eq("new-long-passphrase")
        );
        mockMvc.perform(get("/api/v1/auth/me").session(session))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void temporaryPasswordAccountCannotAccessProtectedEndpoints() throws Exception {
        MvcResult loginResult = mockMvc.perform(post("/api/v1/auth/login")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"loginId":"temporary-employee","password":"correct-password"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mustChangePassword").value(true))
                .andReturn();
        MockHttpSession session = (MockHttpSession) loginResult.getRequest().getSession(false);
        assertThat(session).isNotNull();

        mockMvc.perform(get("/api/v1/auth/other").session(session))
                .andExpect(status().isForbidden());
        mockMvc.perform(get("/api/v1/auth/me").session(session))
                .andExpect(status().isOk());
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration(exclude = {
            DataSourceAutoConfiguration.class,
            HibernateJpaAutoConfiguration.class,
            JpaRepositoriesAutoConfiguration.class
    })
    @ComponentScan(
            basePackages = "com.likers.ams.auth.api",
            useDefaultFilters = false,
            includeFilters = @ComponentScan.Filter(
                    type = FilterType.REGEX,
                    pattern = "com\\.likers\\.ams\\.auth\\.api\\.AuthController"
            )
    )
    @Import({
            SecurityConfiguration.class,
            com.likers.ams.common.api.GlobalExceptionHandler.class,
            TestAuthenticationConfiguration.class
    })
    static class TestApplication {
    }

    @TestConfiguration(proxyBeanMethods = false)
    static class TestAuthenticationConfiguration {
        @Bean
        AuthEventService authEventService() {
            return org.mockito.Mockito.mock(AuthEventService.class);
        }

        @Bean
        com.likers.ams.attendance.SignInHook signInHook() {
            return org.mockito.Mockito.mock(com.likers.ams.attendance.SignInHook.class);
        }

        @Bean
        com.likers.ams.attendance.AttendanceManagementService attendanceManagementService() {
            return org.mockito.Mockito.mock(com.likers.ams.attendance.AttendanceManagementService.class);
        }

        @Bean
        PasswordChangeService passwordChangeService() {
            return org.mockito.Mockito.mock(PasswordChangeService.class);
        }

        @Bean
        @Primary
        AuthenticationProvider testAuthenticationProvider() {
            return new AuthenticationProvider() {
                @Override
                public Authentication authenticate(Authentication authentication) {
                    if (!List.of("employee-1", "temporary-employee").contains(authentication.getName())
                            || !"correct-password".equals(authentication.getCredentials())) {
                        throw new BadCredentialsException("Authentication failed");
                    }

                    List<SimpleGrantedAuthority> authorities = new ArrayList<>();
                    AccountPrincipal principal = new AccountPrincipal(
                            42L,
                            authentication.getName(),
                            "Test Employee",
                            EmployeeRole.EMPLOYEE,
                            "temporary-employee".equals(authentication.getName())
                    );
                    authorities.addAll(principal.getAuthorities().stream()
                            .map(authority -> (SimpleGrantedAuthority) authority)
                            .toList());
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
