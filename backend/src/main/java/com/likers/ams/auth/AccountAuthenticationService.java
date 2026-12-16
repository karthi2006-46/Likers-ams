package com.likers.ams.auth;

import com.likers.ams.security.AmsSecurityProperties;
import com.likers.ams.notification.NotificationService;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Service
public class AccountAuthenticationService {
    private static final String INVALID_CREDENTIALS = "Invalid login ID or password.";

    private final EmployeeAccountRepository employeeAccountRepository;
    private final AuthEventRepository authEventRepository;
    private final PasswordEncoder passwordEncoder;
    private final AmsSecurityProperties securityProperties;
    private final NotificationService notificationService;
    private final Clock clock;

    public AccountAuthenticationService(
            EmployeeAccountRepository employeeAccountRepository,
            AuthEventRepository authEventRepository,
            PasswordEncoder passwordEncoder,
            AmsSecurityProperties securityProperties,
            NotificationService notificationService,
            Clock clock
    ) {
        this.employeeAccountRepository = employeeAccountRepository;
        this.authEventRepository = authEventRepository;
        this.passwordEncoder = passwordEncoder;
        this.securityProperties = securityProperties;
        this.notificationService = notificationService;
        this.clock = clock;
    }

    @Transactional(noRollbackFor = BadCredentialsException.class)
    public AccountPrincipal authenticate(String loginId, String password) {
        String normalizedLoginId = loginId == null ? "" : loginId.trim();
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        EmployeeAccount account = employeeAccountRepository.findByLoginIdForUpdate(normalizedLoginId)
                .orElse(null);

        if (account == null) {
            recordEvent(null, normalizedLoginId, AuthEventType.LOGIN_FAILURE, now);
            throw invalidCredentials();
        }

        if (account.getLockedUntilUtc() != null && account.getLockedUntilUtc().isAfter(now)) {
            recordEvent(account.getId(), normalizedLoginId, AuthEventType.ACCOUNT_LOCKED, now);
            throw invalidCredentials();
        }

        if (account.getLockedUntilUtc() != null) {
            account.setFailedLoginCount(0);
            account.setLockedUntilUtc(null);
        }

        if (!account.isActive() || !passwordEncoder.matches(password, account.getPasswordHash())) {
            registerFailedAttempt(account, normalizedLoginId, now);
            throw invalidCredentials();
        }

        if (account.getFailedLoginCount() != 0 || account.getLockedUntilUtc() != null) {
            account.setFailedLoginCount(0);
            account.setLockedUntilUtc(null);
            account.setUpdatedAtUtc(now);
        }

        recordEvent(account.getId(), normalizedLoginId, AuthEventType.LOGIN_SUCCESS, now);
        return new AccountPrincipal(
                account.getId(),
                account.getLoginId(),
                account.getFirstName() + " " + account.getLastName(),
                account.getRole(),
                account.isMustChangePassword()
        );
    }

    private void registerFailedAttempt(EmployeeAccount account, String loginId, LocalDateTime now) {
        recordEvent(account.getId(), loginId, AuthEventType.LOGIN_FAILURE, now);
        if (account.isActive()) {
            int failedAttempts = account.getFailedLoginCount() + 1;
            account.setFailedLoginCount(failedAttempts);
            account.setUpdatedAtUtc(now);
            if (failedAttempts >= securityProperties.login().maxFailedAttempts()) {
                LocalDateTime lockedUntil = now.plus(securityProperties.login().lockoutDuration());
                account.setLockedUntilUtc(lockedUntil);
                AuthEvent event = recordEvent(account.getId(), loginId, AuthEventType.ACCOUNT_LOCKED, now);
                notificationService.notifyEmployee(
                        account.getId(),
                        "ACCOUNT",
                        "Account locked",
                        "Too many failed sign-ins. The account is locked until " + lockedUntil + " UTC.",
                        "ACCOUNT_LOCKED:" + account.getId() + ":" + event.getId()
                );
            }
        }
    }

    private AuthEvent recordEvent(
            Long employeeId,
            String attemptedLoginId,
            AuthEventType eventType,
            LocalDateTime occurredAtUtc
    ) {
        return authEventRepository.save(new AuthEvent(employeeId, attemptedLoginId, eventType, occurredAtUtc));
    }

    private BadCredentialsException invalidCredentials() {
        return new BadCredentialsException(INVALID_CREDENTIALS);
    }
}
