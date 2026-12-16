package com.likers.ams.auth;

import com.likers.ams.security.AmsSecurityProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PasswordChangeServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-05T10:00:00Z");

    @Mock
    private EmployeeAccountRepository employeeAccountRepository;
    @Mock
    private AuthEventRepository authEventRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private SessionRegistry sessionRegistry;
    @Mock
    private com.likers.ams.notification.NotificationService notificationService;

    private PasswordChangeService service;
    private EmployeeAccount account;
    private AccountPrincipal principal;
    private AmsSecurityProperties securityProperties;

    @BeforeEach
    void setUp() {
        securityProperties = new AmsSecurityProperties(
                new AmsSecurityProperties.Session(Duration.ofHours(8)),
                new AmsSecurityProperties.Login(5, Duration.ofMinutes(15)),
                    new AmsSecurityProperties.Password(12),
                    new AmsSecurityProperties.Cors(java.util.List.of("http://localhost:5173"))
        );
        service = new PasswordChangeService(
                employeeAccountRepository,
                authEventRepository,
                passwordEncoder,
                sessionRegistry,
                new PasswordPolicy(securityProperties),
                notificationService,
                Clock.fixed(NOW, ZoneOffset.UTC)
        );
        lenient().when(authEventRepository.save(any(AuthEvent.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        account = new EmployeeAccount();
        account.setId(42L);
        account.setLoginId("employee-1");
        account.setEmployeeCode("EMP-1");
        account.setEmail("employee@example.test");
        account.setFirstName("Test");
        account.setLastName("Employee");
        account.setRole(EmployeeRole.EMPLOYEE);
        account.setPasswordHash("old-hash");
        account.setActive(true);
        account.setMustChangePassword(true);
        principal = new AccountPrincipal(42L, "employee-1", "Test Employee", EmployeeRole.EMPLOYEE, true);
        when(employeeAccountRepository.findByIdForUpdate(42L)).thenReturn(Optional.of(account));
    }

    @Test
    void validChangeReplacesHashClearsTemporaryPasswordFlagAndExpiresSessions() {
        SessionInformation existingSession = new SessionInformation(
                principal,
                "existing-session",
                Date.from(NOW.minusSeconds(30))
        );
        when(passwordEncoder.matches("temporary-password", "old-hash")).thenReturn(true);
        when(passwordEncoder.matches("new-long-passphrase", "old-hash")).thenReturn(false);
        when(passwordEncoder.encode("new-long-passphrase")).thenReturn("new-hash");
        when(sessionRegistry.getAllSessions(principal, false)).thenReturn(List.of(existingSession));

        service.changePassword(principal, "temporary-password", "new-long-passphrase");

        assertThat(account.getPasswordHash()).isEqualTo("new-hash");
        assertThat(account.isMustChangePassword()).isFalse();
        assertThat(account.getUpdatedAtUtc()).isEqualTo(
                java.time.LocalDateTime.ofInstant(NOW, ZoneOffset.UTC)
        );
        assertThat(existingSession.isExpired()).isTrue();
        ArgumentCaptor<AuthEvent> eventCaptor = ArgumentCaptor.forClass(AuthEvent.class);
        verify(authEventRepository).save(eventCaptor.capture());
        assertThat(eventCaptor.getValue().getEventType()).isEqualTo(AuthEventType.PASSWORD_CHANGED);
        assertThat(eventCaptor.getValue().getAttemptedLoginId()).isEqualTo("employee-1");
    }

    @Test
    void changeRejectsAnIncorrectCurrentPassword() {
        when(passwordEncoder.matches("wrong-current", "old-hash")).thenReturn(false);

        assertThatThrownBy(() ->
                service.changePassword(principal, "wrong-current", "new-long-passphrase"))
                .isInstanceOf(BadCredentialsException.class);

        assertThat(account.getPasswordHash()).isEqualTo("old-hash");
        assertThat(account.isMustChangePassword()).isTrue();
    }

    @Test
    void changeRejectsPasswordsBelowTheConfiguredMinimumLength() {
        when(passwordEncoder.matches("temporary-password", "old-hash")).thenReturn(true);

        assertThatThrownBy(() ->
                service.changePassword(principal, "temporary-password", "short"))
                .isInstanceOf(PasswordPolicyViolationException.class);

        assertThat(account.getPasswordHash()).isEqualTo("old-hash");
        assertThat(account.isMustChangePassword()).isTrue();
    }
}
