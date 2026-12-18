package com.likers.ams.auth;

import com.likers.ams.notification.NotificationService;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneOffset;

@Service
public class PasswordChangeService {
    private final EmployeeAccountRepository employeeAccountRepository;
    private final AuthEventRepository authEventRepository;
    private final PasswordEncoder passwordEncoder;
    private final SessionRegistry sessionRegistry;
    private final PasswordPolicy passwordPolicy;
    private final NotificationService notificationService;
    private final Clock clock;

    public PasswordChangeService(
            EmployeeAccountRepository employeeAccountRepository,
            AuthEventRepository authEventRepository,
            PasswordEncoder passwordEncoder,
            SessionRegistry sessionRegistry,
            PasswordPolicy passwordPolicy,
            NotificationService notificationService,
            Clock clock
    ) {
        this.employeeAccountRepository = employeeAccountRepository;
        this.authEventRepository = authEventRepository;
        this.passwordEncoder = passwordEncoder;
        this.sessionRegistry = sessionRegistry;
        this.passwordPolicy = passwordPolicy;
        this.notificationService = notificationService;
        this.clock = clock;
    }

    @Transactional
    public void changePassword(
            AccountPrincipal principal,
            String currentPassword,
            String newPassword
    ) {
        EmployeeAccount account = employeeAccountRepository.findByIdForUpdate(principal.getEmployeeId())
                .orElseThrow(() -> new UsernameNotFoundException("Authenticated account no longer exists."));
        if (!account.isActive()) {
            throw new BadCredentialsException("Invalid login ID or password.");
        }
        if (!passwordEncoder.matches(currentPassword, account.getPasswordHash())) {
            throw new BadCredentialsException("Current password is incorrect.");
        }

        passwordPolicy.validate(newPassword);
        if (passwordEncoder.matches(newPassword, account.getPasswordHash())) {
            throw new PasswordPolicyViolationException("New password must differ from the current password.");
        }

        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), ZoneOffset.UTC);
        account.setPasswordHash(passwordEncoder.encode(newPassword));
        account.setMustChangePassword(false);
        account.setUpdatedAtUtc(now);
        AuthEvent event = authEventRepository.save(new AuthEvent(
                account.getId(),
                account.getLoginId(),
                AuthEventType.PASSWORD_CHANGED,
                now
        ));
        notificationService.notifyEmployee(
                account.getId(),
                "ACCOUNT",
                "Password changed",
                "Your password was changed and other sessions were signed out.",
                "PASSWORD_CHANGED:" + account.getId() + ":" + event.getId()
        );
        sessionRegistry.getAllSessions(principal, false)
                .forEach(session -> session.expireNow());
    }
}
