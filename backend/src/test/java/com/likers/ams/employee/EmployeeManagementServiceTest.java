package com.likers.ams.employee;

import com.likers.ams.audit.AuditLogService;
import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.auth.PasswordPolicy;
import com.likers.ams.auth.PasswordPolicyViolationException;
import com.likers.ams.security.AmsSecurityProperties;
import com.likers.ams.employee.api.EmployeeCreateRequest;
import com.likers.ams.employee.api.EmployeeUpdateRequest;
import com.likers.ams.notification.WelcomeEmailService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class EmployeeManagementServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-05T10:00:00Z");
    private static final Long ADMIN_ID = 7L;
    private static final Long EMPLOYEE_ID = 42L;

    @Mock
    private EmployeeAccountRepository employeeAccountRepository;
    @Mock
    private PasswordEncoder passwordEncoder;
    @Mock
    private AuditLogService auditLogService;
    @Mock
    private SessionRegistry sessionRegistry;
    @Mock
    private WelcomeEmailService welcomeEmailService;

    private EmployeeManagementService service;

    @BeforeEach
    void setUp() {
        AmsSecurityProperties properties = new AmsSecurityProperties(
                new AmsSecurityProperties.Session(Duration.ofHours(8)),
                new AmsSecurityProperties.Login(5, Duration.ofMinutes(15)),
                    new AmsSecurityProperties.Password(12),
                    new AmsSecurityProperties.Cors(java.util.List.of("http://localhost:5173"))
        );
        service = new EmployeeManagementService(
                employeeAccountRepository,
                passwordEncoder,
                new PasswordPolicy(properties),
                auditLogService,
                sessionRegistry,
                welcomeEmailService,
                Clock.fixed(NOW, ZoneOffset.UTC)
        );
    }

    @Test
    void createsEmployeeWithEncodedTemporaryPasswordAndAuditsNoCredential() {
        when(passwordEncoder.encode("temporary-passphrase"))
                .thenReturn("bcrypt-hash");
        when(employeeAccountRepository.save(any(EmployeeAccount.class)))
                .thenAnswer(invocation -> {
                    EmployeeAccount account = invocation.getArgument(0);
                    account.setId(EMPLOYEE_ID);
                    return account;
                });

        var response = service.create(createRequest(), ADMIN_ID);

        assertThat(response.id()).isEqualTo(EMPLOYEE_ID);
        assertThat(response.loginId()).isEqualTo("employee-1");
        assertThat(response.email()).isEqualTo("employee@example.test");
        ArgumentCaptor<EmployeeAccount> accountCaptor = ArgumentCaptor.forClass(EmployeeAccount.class);
        verify(employeeAccountRepository).save(accountCaptor.capture());
        EmployeeAccount saved = accountCaptor.getValue();
        assertThat(saved.getRole()).isEqualTo(EmployeeRole.EMPLOYEE);
        assertThat(saved.getPasswordHash()).isEqualTo("bcrypt-hash");
        assertThat(saved.isMustChangePassword()).isTrue();
        assertThat(saved.isActive()).isTrue();
        assertThat(saved.getCreatedAtUtc()).isEqualTo(LocalDateTime.ofInstant(NOW, ZoneOffset.UTC));
        verify(auditLogService).record(
                eq(ADMIN_ID),
                eq("EMPLOYEE_CREATED"),
                eq("EMPLOYEE"),
                eq(EMPLOYEE_ID.toString()),
                eq(null),
                org.mockito.ArgumentMatchers.argThat(values ->
                        values.containsKey("email")
                                && !values.containsKey("password")
                                && !values.containsKey("passwordHash")
                                && !values.containsKey("initialPassword"))
        );
    }

    @Test
    void creationSucceedsWhenWelcomeEmailPreparationFailsAndNeverExposesThePassword() {
        when(passwordEncoder.encode("temporary-passphrase")).thenReturn("bcrypt-hash");
        when(employeeAccountRepository.save(any(EmployeeAccount.class)))
                .thenAnswer(invocation -> {
                    EmployeeAccount account = invocation.getArgument(0);
                    account.setId(EMPLOYEE_ID);
                    return account;
                });
        org.mockito.Mockito.doThrow(new IllegalStateException("mail unavailable"))
                .when(welcomeEmailService).prepare(any(), eq("temporary-passphrase"));

        var response = service.create(createRequest(), ADMIN_ID);

        assertThat(response.id()).isEqualTo(EMPLOYEE_ID);
        assertThat(response.toString()).doesNotContain("temporary-passphrase");
        assertThat(response.toString()).doesNotContain("bcrypt-hash");
    }

    @Test
    void preparesPasswordFreeWelcomeEmailAfterSavingTheEmployee() {
        when(passwordEncoder.encode("temporary-passphrase")).thenReturn("bcrypt-hash");
        when(employeeAccountRepository.save(any(EmployeeAccount.class)))
                .thenAnswer(invocation -> {
                    EmployeeAccount account = invocation.getArgument(0);
                    account.setId(EMPLOYEE_ID);
                    return account;
                });

        var response = service.create(createRequest(), ADMIN_ID);

        verify(welcomeEmailService).prepare(any(EmployeeAccount.class), eq("temporary-passphrase"));
        assertThat(response.toString()).doesNotContain("temporary-passphrase");
    }

    @Test
    void rejectsDuplicateLoginIdWithoutCreatingAnAccount() {
        when(employeeAccountRepository.existsByLoginIdIgnoreCase("employee-1")).thenReturn(true);

        assertThatThrownBy(() -> service.create(createRequest(), ADMIN_ID))
                .isInstanceOf(EmployeeConflictException.class);

        verify(employeeAccountRepository, never()).save(any(EmployeeAccount.class));
        verify(auditLogService, never()).record(any(), any(), any(), any(), any(), any());
    }

    @Test
    void rejectsDuplicateEmployeeCodeWithoutCreatingAnAccount() {
        when(employeeAccountRepository.existsByEmployeeCodeIgnoreCase("EMP-1")).thenReturn(true);

        assertThatThrownBy(() -> service.create(createRequest(), ADMIN_ID))
                .isInstanceOf(EmployeeConflictException.class);

        verify(employeeAccountRepository, never()).save(any(EmployeeAccount.class));
    }

    @Test
    void rejectsDuplicateEmailWithoutCreatingAnAccount() {
        when(employeeAccountRepository.existsByEmailIgnoreCase("employee@example.test")).thenReturn(true);

        assertThatThrownBy(() -> service.create(createRequest(), ADMIN_ID))
                .isInstanceOf(EmployeeConflictException.class);

        verify(employeeAccountRepository, never()).save(any(EmployeeAccount.class));
    }

    @Test
    void rejectsInitialPasswordBelowConfiguredMinimum() {
        EmployeeCreateRequest request = new EmployeeCreateRequest(
                "employee-1", "EMP-1", "employee@example.test", "Test", "Employee",
                "Engineering", "Developer", "short"
        );

        assertThatThrownBy(() -> service.create(request, ADMIN_ID))
                .isInstanceOf(PasswordPolicyViolationException.class);

        verify(passwordEncoder, never()).encode(any());
        verify(employeeAccountRepository, never()).save(any(EmployeeAccount.class));
    }

    @Test
    void updatesProfileWithoutChangingAccountRoleOrActivationAndAuditsOldAndNewValues() {
        EmployeeAccount account = employeeAccount();
        account.setActive(false);
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(account));
        when(employeeAccountRepository.existsByLoginIdIgnoreCaseAndIdNot("employee-1", EMPLOYEE_ID))
                .thenReturn(false);
        when(employeeAccountRepository.existsByEmployeeCodeIgnoreCaseAndIdNot("EMP-1", EMPLOYEE_ID))
                .thenReturn(false);
        when(employeeAccountRepository.existsByEmailIgnoreCaseAndIdNot("new@example.test", EMPLOYEE_ID))
                .thenReturn(false);
        when(employeeAccountRepository.save(account)).thenReturn(account);

        var response = service.update(updateRequest(), EMPLOYEE_ID, ADMIN_ID);

        assertThat(response.email()).isEqualTo("new@example.test");
        assertThat(account.getEmail()).isEqualTo("new@example.test");
        assertThat(account.getRole()).isEqualTo(EmployeeRole.EMPLOYEE);
        assertThat(account.isActive()).isFalse();
        assertThat(account.getUpdatedAtUtc()).isEqualTo(LocalDateTime.ofInstant(NOW, ZoneOffset.UTC));
        verify(auditLogService).record(
                eq(ADMIN_ID),
                eq("EMPLOYEE_UPDATED"),
                eq("EMPLOYEE"),
                eq(EMPLOYEE_ID.toString()),
                org.mockito.ArgumentMatchers.argThat(values ->
                        "employee@example.test".equals(values.get("email"))),
                org.mockito.ArgumentMatchers.argThat(values ->
                        "new@example.test".equals(values.get("email")))
        );
    }

    @Test
    void doesNotAllowAnEmployeeToTakeAnotherEmployeesLoginId() {
        EmployeeAccount account = employeeAccount();
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(account));
        when(employeeAccountRepository.existsByLoginIdIgnoreCaseAndIdNot("other-login", EMPLOYEE_ID))
                .thenReturn(true);
        EmployeeUpdateRequest request = new EmployeeUpdateRequest(
                "other-login", "EMP-1", "employee@example.test", "Test", "Employee",
                "Engineering", "Developer"
        );

        assertThatThrownBy(() -> service.update(request, EMPLOYEE_ID, ADMIN_ID))
                .isInstanceOf(EmployeeConflictException.class);

        assertThat(account.getLoginId()).isEqualTo("employee-1");
        verify(employeeAccountRepository, never()).save(account);
    }

    @Test
    void returnsNotFoundWhenUpdatingAnUnknownEmployee() {
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.update(updateRequest(), EMPLOYEE_ID, ADMIN_ID))
                .isInstanceOf(EmployeeNotFoundException.class);
    }

    @Test
    void listsOnlyEmployeeAccountsWithRequestedFiltersAndPagination() {
        EmployeeAccount account = employeeAccount();
        when(employeeAccountRepository.searchEmployees("dev", true, PageRequest.of(1, 10)))
                .thenReturn(new PageImpl<>(List.of(account), PageRequest.of(1, 10), 11));

        var page = service.list(" dev ", true, PageRequest.of(1, 10));

        assertThat(page.content()).hasSize(1);
        assertThat(page.content().getFirst().id()).isEqualTo(EMPLOYEE_ID);
        assertThat(page.page()).isEqualTo(1);
        assertThat(page.totalElements()).isEqualTo(11);
        assertThat(page.totalPages()).isEqualTo(2);
        verify(employeeAccountRepository).searchEmployees("dev", true, PageRequest.of(1, 10));
    }

    @Test
    void deactivatesAnEmployeeAndRecordsTheStatusChange() {
        EmployeeAccount account = employeeAccount();
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(account));
        when(employeeAccountRepository.save(account)).thenReturn(account);

        service.setActive(EMPLOYEE_ID, false, ADMIN_ID);

        assertThat(account.isActive()).isFalse();
        assertThat(account.getUpdatedAtUtc()).isEqualTo(LocalDateTime.ofInstant(NOW, ZoneOffset.UTC));
        verify(auditLogService).record(
                ADMIN_ID,
                "EMPLOYEE_DEACTIVATED",
                "EMPLOYEE",
                EMPLOYEE_ID.toString(),
                Map.of("active", true),
                Map.of("active", false)
        );
    }

    @Test
    void deactivationExpiresExistingEmployeeSessions() {
        EmployeeAccount account = employeeAccount();
        AccountPrincipal principal = new AccountPrincipal(
                EMPLOYEE_ID,
                account.getLoginId(),
                "Test Employee",
                EmployeeRole.EMPLOYEE,
                false
        );
        SessionInformation session = new SessionInformation(
                principal,
                "employee-session",
                Date.from(NOW.minusSeconds(30))
        );
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(account));
        when(employeeAccountRepository.save(account)).thenReturn(account);
        when(sessionRegistry.getAllSessions(principal, false)).thenReturn(List.of(session));

        TransactionSynchronizationManager.initSynchronization();
        try {
            service.setActive(EMPLOYEE_ID, false, ADMIN_ID);
            assertThat(session.isExpired()).isFalse();
            TransactionSynchronizationManager.getSynchronizations()
                    .forEach(synchronization -> synchronization.afterCommit());
            assertThat(session.isExpired()).isTrue();
        } finally {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void doesNotCreateAuditEntriesForAnUnchangedActivationState() {
        EmployeeAccount account = employeeAccount();
        when(employeeAccountRepository.findByIdForUpdate(EMPLOYEE_ID)).thenReturn(Optional.of(account));

        service.setActive(EMPLOYEE_ID, true, ADMIN_ID);

        verify(employeeAccountRepository, never()).save(account);
        verify(auditLogService, never()).record(any(), any(), any(), any(), any(), any());
    }

    @Test
    void getsAnEmployeeWithoutExposingItsPasswordHash() {
        when(employeeAccountRepository.findById(EMPLOYEE_ID)).thenReturn(Optional.of(employeeAccount()));

        var response = service.get(EMPLOYEE_ID);

        assertThat(response.loginId()).isEqualTo("employee-1");
        assertThat(response.toString()).doesNotContain("bcrypt-hash");
    }

    private EmployeeCreateRequest createRequest() {
        return new EmployeeCreateRequest(
                " employee-1 ", " EMP-1 ", " employee@example.test ", " Test ", " Employee ",
                " Engineering ", " Developer ", "temporary-passphrase"
        );
    }

    private EmployeeUpdateRequest updateRequest() {
        return new EmployeeUpdateRequest(
                "employee-1", "EMP-1", "new@example.test", "Test", "Employee",
                "Engineering", "Developer"
        );
    }

    private EmployeeAccount employeeAccount() {
        EmployeeAccount account = new EmployeeAccount();
        account.setId(EMPLOYEE_ID);
        account.setLoginId("employee-1");
        account.setEmployeeCode("EMP-1");
        account.setEmail("employee@example.test");
        account.setFirstName("Test");
        account.setLastName("Employee");
        account.setDepartment("Engineering");
        account.setDesignation("Developer");
        account.setRole(EmployeeRole.EMPLOYEE);
        account.setPasswordHash("bcrypt-hash");
        account.setActive(true);
        account.setMustChangePassword(false);
        account.setCreatedAtUtc(LocalDateTime.ofInstant(NOW.minusSeconds(60), ZoneOffset.UTC));
        account.setUpdatedAtUtc(LocalDateTime.ofInstant(NOW.minusSeconds(60), ZoneOffset.UTC));
        return account;
    }
}
