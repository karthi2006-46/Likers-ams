package com.likers.ams.auth;

import com.likers.ams.security.AmsSecurityProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AdminBootstrapServiceTest {
    private static final Instant NOW = Instant.parse("2026-12-05T10:00:00Z");

    @Mock
    private EmployeeAccountRepository employeeAccountRepository;
    @Mock
    private PasswordEncoder passwordEncoder;

    private AdminBootstrapService service;

    @BeforeEach
    void setUp() {
        TransactionSynchronizationManager.initSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        service = new AdminBootstrapService(
                employeeAccountRepository,
                passwordEncoder,
                new PasswordPolicy(new AmsSecurityProperties(
                        new AmsSecurityProperties.Session(Duration.ofHours(8)),
                        new AmsSecurityProperties.Login(5, Duration.ofMinutes(15)),
                                new AmsSecurityProperties.Password(12),
                                new AmsSecurityProperties.Cors(java.util.List.of("http://localhost:5173"))
                )),
                Clock.fixed(NOW, ZoneOffset.UTC)
        );
        when(employeeAccountRepository.acquireAdminBootstrapLock()).thenReturn(1);
    }

    @AfterEach
    void clearTransactionSynchronization() {
        TransactionSynchronizationManager.clearSynchronization();
        TransactionSynchronizationManager.setActualTransactionActive(false);
    }

    @Test
    void createsOneActiveAdminWithHashedTemporaryPassword() {
        when(employeeAccountRepository.existsByRole(EmployeeRole.ADMIN)).thenReturn(false);
        when(passwordEncoder.encode("bootstrap-passphrase")).thenReturn("bcrypt-hash");

        service.bootstrap(new AdminBootstrapService.BootstrapAdmin(
                "admin-1",
                "ADMIN-1",
                "admin@example.test",
                "System",
                "Administrator",
                "bootstrap-passphrase"
        ));

        ArgumentCaptor<EmployeeAccount> accountCaptor = ArgumentCaptor.forClass(EmployeeAccount.class);
        verify(employeeAccountRepository).save(accountCaptor.capture());
        EmployeeAccount account = accountCaptor.getValue();
        assertThat(account.getRole()).isEqualTo(EmployeeRole.ADMIN);
        assertThat(account.getPasswordHash()).isEqualTo("bcrypt-hash");
        assertThat(account.isActive()).isTrue();
        assertThat(account.isMustChangePassword()).isTrue();
        assertThat(account.getCreatedAtUtc()).isEqualTo(LocalDateTime.ofInstant(NOW, ZoneOffset.UTC));
        verify(employeeAccountRepository, never()).releaseAdminBootstrapLock();
        completeTransaction(TransactionSynchronization.STATUS_COMMITTED);
        verify(employeeAccountRepository).releaseAdminBootstrapLock();
    }

    @Test
    void refusesToCreateAnotherAdminAndAlwaysReleasesBootstrapLock() {
        when(employeeAccountRepository.existsByRole(EmployeeRole.ADMIN)).thenReturn(true);

        assertThatThrownBy(() -> service.bootstrap(new AdminBootstrapService.BootstrapAdmin(
                "admin-2",
                "ADMIN-2",
                "admin2@example.test",
                "Another",
                "Administrator",
                "bootstrap-passphrase"
        ))).isInstanceOf(IllegalStateException.class);

        verify(employeeAccountRepository, never()).save(org.mockito.ArgumentMatchers.any());
        verify(employeeAccountRepository, never()).releaseAdminBootstrapLock();
        completeTransaction(TransactionSynchronization.STATUS_ROLLED_BACK);
        verify(employeeAccountRepository).releaseAdminBootstrapLock();
    }

    @Test
    void refusesToProceedWhenTheOneTimeBootstrapLockIsUnavailable() {
        when(employeeAccountRepository.acquireAdminBootstrapLock()).thenReturn(0);

        assertThatThrownBy(() -> service.bootstrap(new AdminBootstrapService.BootstrapAdmin(
                "admin-1",
                "ADMIN-1",
                "admin@example.test",
                "System",
                "Administrator",
                "bootstrap-passphrase"
        ))).isInstanceOf(IllegalStateException.class);

        verify(employeeAccountRepository, never()).existsByRole(EmployeeRole.ADMIN);
        verify(employeeAccountRepository, never()).save(org.mockito.ArgumentMatchers.any());
        verify(employeeAccountRepository, never()).releaseAdminBootstrapLock();
    }

    private void completeTransaction(int status) {
        TransactionSynchronizationManager.getSynchronizations()
                .forEach(synchronization -> synchronization.afterCompletion(status));
    }
}
