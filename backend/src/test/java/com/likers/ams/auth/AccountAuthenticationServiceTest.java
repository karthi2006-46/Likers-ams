package com.likers.ams.auth;

import com.likers.ams.security.AmsSecurityProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AccountAuthenticationServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-05T10:00:00Z");

    @Mock
    private EmployeeAccountRepository employeeAccountRepository;
    @Mock
    private AuthEventRepository authEventRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private com.likers.ams.notification.NotificationService notificationService;

    private AccountAuthenticationService service;

    @BeforeEach
    void setUp() {
        service = new AccountAuthenticationService(
                employeeAccountRepository,
                authEventRepository,
                passwordEncoder,
                new AmsSecurityProperties(
                        new AmsSecurityProperties.Session(Duration.ofHours(8)),
                        new AmsSecurityProperties.Login(5, Duration.ofMinutes(15)),
                            new AmsSecurityProperties.Password(12),
                            new AmsSecurityProperties.Cors(java.util.List.of("http://localhost:5173"))
                ),
                notificationService,
                Clock.fixed(NOW, ZoneOffset.UTC)
        );
    }

    @Test
    void validCredentialsAuthenticateAndResetConsecutiveFailures() {
        EmployeeAccount account = account();
        account.setFailedLoginCount(3);
        account.setLockedUntilUtc(LocalDateTime.ofInstant(NOW.minusSeconds(1), ZoneOffset.UTC));
        when(employeeAccountRepository.findByLoginIdForUpdate("employee-1"))
                .thenReturn(Optional.of(account));
        when(passwordEncoder.matches("correct-password", "bcrypt-hash")).thenReturn(true);

        AccountPrincipal principal = service.authenticate("employee-1", "correct-password");

        assertThat(principal.getUsername()).isEqualTo("employee-1");
        assertThat(principal.getPassword()).isEmpty();
        assertThat(principal.getAuthorities())
                .extracting("authority")
                .containsExactly("ROLE_EMPLOYEE");
        assertThat(account.getFailedLoginCount()).isZero();
        assertThat(account.getLockedUntilUtc()).isNull();
        ArgumentCaptor<AuthEvent> eventCaptor = ArgumentCaptor.forClass(AuthEvent.class);
        verify(authEventRepository).save(eventCaptor.capture());
        assertThat(eventCaptor.getValue().getEventType()).isEqualTo(AuthEventType.LOGIN_SUCCESS);
    }

    @Test
    void fifthConsecutiveFailureLocksAccountAndRecordsBothEvents() {
        EmployeeAccount account = account();
        account.setFailedLoginCount(4);
        when(employeeAccountRepository.findByLoginIdForUpdate("employee-1"))
                .thenReturn(Optional.of(account));
        when(passwordEncoder.matches("wrong-password", "bcrypt-hash")).thenReturn(false);
        when(authEventRepository.save(any(AuthEvent.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        assertThatThrownBy(() -> service.authenticate("employee-1", "wrong-password"))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessage("Invalid login ID or password.");

        assertThat(account.getFailedLoginCount()).isEqualTo(5);
        assertThat(account.getLockedUntilUtc())
                .isEqualTo(LocalDateTime.ofInstant(NOW.plus(Duration.ofMinutes(15)), ZoneOffset.UTC));
        ArgumentCaptor<AuthEvent> eventCaptor = ArgumentCaptor.forClass(AuthEvent.class);
        verify(authEventRepository, org.mockito.Mockito.times(2)).save(eventCaptor.capture());
        assertThat(eventCaptor.getAllValues())
                .extracting(AuthEvent::getEventType)
                .containsExactly(AuthEventType.LOGIN_FAILURE, AuthEventType.ACCOUNT_LOCKED);
    }

    @Test
    void unknownLoginUsesSameFailureAndRecordsNoPasswordOrIdentity() {
        when(employeeAccountRepository.findByLoginIdForUpdate("unknown"))
                .thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.authenticate("unknown", "not-a-password"))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessage("Invalid login ID or password.");

        ArgumentCaptor<AuthEvent> eventCaptor = ArgumentCaptor.forClass(AuthEvent.class);
        verify(authEventRepository).save(eventCaptor.capture());
        AuthEvent event = eventCaptor.getValue();
        assertThat(event.getEventType()).isEqualTo(AuthEventType.LOGIN_FAILURE);
        assertThat(event.getEmployeeId()).isNull();
        assertThat(event.getAttemptedLoginId()).isEqualTo("unknown");
    }

    @Test
    void activeLockoutRejectsWithoutCheckingPasswordOrIncrementingCount() {
        EmployeeAccount account = account();
        account.setFailedLoginCount(5);
        account.setLockedUntilUtc(LocalDateTime.ofInstant(NOW.plusSeconds(60), ZoneOffset.UTC));
        when(employeeAccountRepository.findByLoginIdForUpdate("employee-1"))
                .thenReturn(Optional.of(account));

        assertThatThrownBy(() -> service.authenticate("employee-1", "correct-password"))
                .isInstanceOf(BadCredentialsException.class)
                .hasMessage("Invalid login ID or password.");

        assertThat(account.getFailedLoginCount()).isEqualTo(5);
        verify(passwordEncoder, never()).matches(any(), any());
        verify(authEventRepository).save(any(AuthEvent.class));
    }

    private EmployeeAccount account() {
        EmployeeAccount account = new EmployeeAccount();
        account.setId(42L);
        account.setLoginId("employee-1");
        account.setEmployeeCode("EMP-1");
        account.setEmail("employee@example.test");
        account.setFirstName("Test");
        account.setLastName("Employee");
        account.setRole(EmployeeRole.EMPLOYEE);
        account.setPasswordHash("bcrypt-hash");
        account.setActive(true);
        account.setMustChangePassword(false);
        account.setFailedLoginCount(0);
        return account;
    }
}
