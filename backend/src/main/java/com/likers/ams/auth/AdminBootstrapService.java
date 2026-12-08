package com.likers.ams.auth;

import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Service
public class AdminBootstrapService {
    private final EmployeeAccountRepository employeeAccountRepository;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicy passwordPolicy;
    private final Clock clock;

    public AdminBootstrapService(
            EmployeeAccountRepository employeeAccountRepository,
            PasswordEncoder passwordEncoder,
            PasswordPolicy passwordPolicy,
            Clock clock
    ) {
        this.employeeAccountRepository = employeeAccountRepository;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicy = passwordPolicy;
        this.clock = clock;
    }

    @Transactional
    public void bootstrap(BootstrapAdmin request) {
        String loginId = requireValue(request.loginId(), "login ID");
        String employeeCode = requireValue(request.employeeCode(), "employee code");
        String email = requireValue(request.email(), "email");
        String firstName = requireValue(request.firstName(), "first name");
        String lastName = requireValue(request.lastName(), "last name");
        passwordPolicy.validate(request.temporaryPassword());

        if (!Integer.valueOf(1).equals(employeeAccountRepository.acquireAdminBootstrapLock())) {
            throw new IllegalStateException("Admin bootstrap is already running or unavailable.");
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCompletion(int status) {
                employeeAccountRepository.releaseAdminBootstrapLock();
            }
        });

        if (employeeAccountRepository.existsByRole(EmployeeRole.ADMIN)) {
            throw new IllegalStateException("An Admin account already exists; bootstrap is one-time only.");
        }

        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        EmployeeAccount account = new EmployeeAccount();
        account.setLoginId(loginId);
        account.setEmployeeCode(employeeCode);
        account.setEmail(email);
        account.setFirstName(firstName);
        account.setLastName(lastName);
        account.setRole(EmployeeRole.ADMIN);
        account.setPasswordHash(passwordEncoder.encode(request.temporaryPassword()));
        account.setMustChangePassword(true);
        account.setActive(true);
        account.setFailedLoginCount(0);
        account.setCreatedAtUtc(now);
        account.setUpdatedAtUtc(now);
        employeeAccountRepository.save(account);
    }

    private String requireValue(String value, String name) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("Bootstrap " + name + " is required.");
        }
        return value.trim();
    }

    public record BootstrapAdmin(
            String loginId,
            String employeeCode,
            String email,
            String firstName,
            String lastName,
            String temporaryPassword
    ) {
    }
}
