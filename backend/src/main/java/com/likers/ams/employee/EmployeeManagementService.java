package com.likers.ams.employee;

import com.likers.ams.audit.AuditLogService;
import com.likers.ams.auth.AccountPrincipal;
import com.likers.ams.auth.EmployeeAccount;
import com.likers.ams.auth.EmployeeAccountRepository;
import com.likers.ams.auth.EmployeeRole;
import com.likers.ams.auth.PasswordPolicy;
import com.likers.ams.employee.api.EmployeeCreateRequest;
import com.likers.ams.employee.api.EmployeePageResponse;
import com.likers.ams.employee.api.EmployeeResponse;
import com.likers.ams.employee.api.EmployeeUpdateRequest;
import com.likers.ams.notification.WelcomeEmailService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.core.session.SessionInformation;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

@Service
public class EmployeeManagementService {
    private static final Logger log = LoggerFactory.getLogger(EmployeeManagementService.class);

    private final EmployeeAccountRepository employeeAccountRepository;
    private final PasswordEncoder passwordEncoder;
    private final PasswordPolicy passwordPolicy;
    private final AuditLogService auditLogService;
    private final SessionRegistry sessionRegistry;
    private final WelcomeEmailService welcomeEmailService;
    private final Clock clock;

    public EmployeeManagementService(
            EmployeeAccountRepository employeeAccountRepository,
            PasswordEncoder passwordEncoder,
            PasswordPolicy passwordPolicy,
            AuditLogService auditLogService,
            SessionRegistry sessionRegistry,
            WelcomeEmailService welcomeEmailService,
            Clock clock
    ) {
        this.employeeAccountRepository = employeeAccountRepository;
        this.passwordEncoder = passwordEncoder;
        this.passwordPolicy = passwordPolicy;
        this.auditLogService = auditLogService;
        this.sessionRegistry = sessionRegistry;
        this.welcomeEmailService = welcomeEmailService;
        this.clock = clock;
    }

    @Transactional
    public EmployeeResponse create(EmployeeCreateRequest request, Long actorId) {
        String loginId = normalize(request.loginId());
        String employeeCode = normalize(request.employeeCode());
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        ensureIdentifiersAvailable(loginId, employeeCode, email);
        passwordPolicy.validate(request.initialPassword());

        LocalDateTime now = utcNow();
        EmployeeAccount account = new EmployeeAccount();
        account.setLoginId(loginId);
        account.setEmployeeCode(employeeCode);
        account.setEmail(email);
        applyProfile(
                account,
                request.firstName(),
                request.lastName(),
                request.department(),
                request.designation()
        );
        account.setRole(EmployeeRole.EMPLOYEE);
        account.setPasswordHash(passwordEncoder.encode(request.initialPassword()));
        account.setMustChangePassword(true);
        account.setActive(true);
        account.setFailedLoginCount(0);
        account.setLockedUntilUtc(null);
        account.setCreatedAtUtc(now);
        account.setUpdatedAtUtc(now);

        EmployeeAccount saved = employeeAccountRepository.save(account);
        auditLogService.record(
                actorId,
                "EMPLOYEE_CREATED",
                "EMPLOYEE",
                saved.getId().toString(),
                null,
                snapshot(saved)
        );
        prepareWelcomeEmailAfterCommit(saved, request.initialPassword());
        return toResponse(saved);
    }

    @Transactional
    public EmployeeResponse update(EmployeeUpdateRequest request, Long employeeId, Long actorId) {
        EmployeeAccount account = findEmployeeForUpdate(employeeId);
        String loginId = normalize(request.loginId());
        String employeeCode = normalize(request.employeeCode());
        String email = request.email().trim().toLowerCase(Locale.ROOT);
        ensureIdentifiersAvailable(loginId, employeeCode, email, employeeId);

        Map<String, Object> before = snapshot(account);
        account.setLoginId(loginId);
        account.setEmployeeCode(employeeCode);
        account.setEmail(email);
        applyProfile(
                account,
                request.firstName(),
                request.lastName(),
                request.department(),
                request.designation()
        );
        account.setUpdatedAtUtc(utcNow());
        EmployeeAccount saved = employeeAccountRepository.save(account);
        auditLogService.record(
                actorId,
                "EMPLOYEE_UPDATED",
                "EMPLOYEE",
                saved.getId().toString(),
                before,
                snapshot(saved)
        );
        return toResponse(saved);
    }

    @Transactional(readOnly = true)
    public EmployeeResponse get(Long employeeId) {
        return employeeAccountRepository.findById(employeeId)
                .filter(account -> account.getRole() == EmployeeRole.EMPLOYEE)
                .map(this::toResponse)
                .orElseThrow(() -> new EmployeeNotFoundException(employeeId));
    }

    @Transactional(readOnly = true)
    public EmployeePageResponse list(String search, Boolean active, Pageable pageable) {
        String normalizedSearch = search == null || search.isBlank() ? null : search.trim();
        Page<EmployeeAccount> accounts =
                employeeAccountRepository.searchEmployees(normalizedSearch, active, pageable);
        return new EmployeePageResponse(
                accounts.getContent().stream().map(this::toResponse).toList(),
                accounts.getNumber(),
                accounts.getSize(),
                accounts.getTotalElements(),
                accounts.getTotalPages()
        );
    }

    @Transactional
    public EmployeeResponse setActive(Long employeeId, boolean active, Long actorId) {
        EmployeeAccount account = findEmployeeForUpdate(employeeId);
        if (account.isActive() == active) {
            return toResponse(account);
        }

        boolean wasActive = account.isActive();
        account.setActive(active);
        account.setUpdatedAtUtc(utcNow());
        EmployeeAccount saved = employeeAccountRepository.save(account);
        auditLogService.record(
                actorId,
                active ? "EMPLOYEE_ACTIVATED" : "EMPLOYEE_DEACTIVATED",
                "EMPLOYEE",
                saved.getId().toString(),
                Map.of("active", wasActive),
                Map.of("active", active)
        );
        if (!active) {
            expireSessionsAfterCommit(saved);
        }
        return toResponse(saved);
    }

    private EmployeeAccount findEmployeeForUpdate(Long employeeId) {
        return employeeAccountRepository.findByIdForUpdate(employeeId)
                .filter(account -> account.getRole() == EmployeeRole.EMPLOYEE)
                .orElseThrow(() -> new EmployeeNotFoundException(employeeId));
    }

    private void prepareWelcomeEmailAfterCommit(EmployeeAccount account, String temporaryPassword) {
        Runnable prepare = () -> {
            try {
                welcomeEmailService.prepare(account, temporaryPassword);
            } catch (RuntimeException exception) {
                // A welcome email problem must never fail or roll back employee creation.
                log.warn("Welcome email enqueue failed for employee {}: {}",
                        account.getId(), exception.getClass().getSimpleName());
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    prepare.run();
                }
            });
        } else {
            prepare.run();
        }
    }

    private void expireSessionsAfterCommit(EmployeeAccount account) {
        AccountPrincipal principal = new AccountPrincipal(
                account.getId(),
                account.getLoginId(),
                account.getFirstName() + " " + account.getLastName(),
                account.getRole(),
                account.isMustChangePassword()
        );
        Runnable expireSessions = () -> sessionRegistry.getAllSessions(principal, false)
                .forEach(SessionInformation::expireNow);
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    expireSessions.run();
                }
            });
        } else {
            expireSessions.run();
        }
    }

    private void ensureIdentifiersAvailable(String loginId, String employeeCode, String email) {
        if (employeeAccountRepository.existsByLoginIdIgnoreCase(loginId)) {
            throw new EmployeeConflictException("Login ID is already in use.");
        }
        if (employeeAccountRepository.existsByEmployeeCodeIgnoreCase(employeeCode)) {
            throw new EmployeeConflictException("Employee code is already in use.");
        }
        if (employeeAccountRepository.existsByEmailIgnoreCase(email)) {
            throw new EmployeeConflictException("Email address is already in use.");
        }
    }

    private void ensureIdentifiersAvailable(
            String loginId,
            String employeeCode,
            String email,
            Long currentEmployeeId
    ) {
        if (employeeAccountRepository.existsByLoginIdIgnoreCaseAndIdNot(loginId, currentEmployeeId)) {
            throw new EmployeeConflictException("Login ID is already in use.");
        }
        if (employeeAccountRepository.existsByEmployeeCodeIgnoreCaseAndIdNot(employeeCode, currentEmployeeId)) {
            throw new EmployeeConflictException("Employee code is already in use.");
        }
        if (employeeAccountRepository.existsByEmailIgnoreCaseAndIdNot(email, currentEmployeeId)) {
            throw new EmployeeConflictException("Email address is already in use.");
        }
    }

    private void applyProfile(
            EmployeeAccount account,
            String firstName,
            String lastName,
            String department,
            String designation
    ) {
        account.setFirstName(firstName.trim());
        account.setLastName(lastName.trim());
        account.setDepartment(normalizeOptional(department));
        account.setDesignation(normalizeOptional(designation));
    }

    private Map<String, Object> snapshot(EmployeeAccount account) {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("loginId", account.getLoginId());
        values.put("employeeCode", account.getEmployeeCode());
        values.put("email", account.getEmail());
        values.put("firstName", account.getFirstName());
        values.put("lastName", account.getLastName());
        values.put("department", account.getDepartment());
        values.put("designation", account.getDesignation());
        values.put("active", account.isActive());
        return values;
    }

    private EmployeeResponse toResponse(EmployeeAccount account) {
        return new EmployeeResponse(
                account.getId(),
                account.getLoginId(),
                account.getEmployeeCode(),
                account.getEmail(),
                account.getFirstName(),
                account.getLastName(),
                account.getDepartment(),
                account.getDesignation(),
                account.isActive(),
                account.getCreatedAtUtc(),
                account.getUpdatedAtUtc()
        );
    }

    private String normalize(String value) {
        return value.trim();
    }

    private String normalizeOptional(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private LocalDateTime utcNow() {
        return LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
    }
}
